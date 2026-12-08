package com.grydfynd.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.dto.WebhookReceiptResponse;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.entity.WebhookEvent;
import com.grydfynd.payment.enums.*;
import com.grydfynd.payment.exception.GatewayTimeoutException;
import com.grydfynd.payment.exception.GatewayUnavailableException;
import com.grydfynd.payment.exception.WebhookSignatureException;
import com.grydfynd.payment.gateway.*;
import com.grydfynd.payment.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent Razorpay webhook inbox + idempotent processor.
 * Verifies exact raw request body signatures, persists deduplicated sanitized payloads,
 * prevents out-of-order state regression, and routes captures into PaymentOrchestrationService.
 */
@Service
public class WebhookProcessingService {

    private static final Logger log = LoggerFactory.getLogger(WebhookProcessingService.class);

    private final TransactionTemplate txTemplate;
    private final PaymentProperties properties;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final PaymentRecordRepository paymentRecordRepository;
    private final RefundRepository refundRepository;
    private final ReconciliationWorkRepository reconciliationWorkRepository;
    private final PaymentOrchestrationService orchestrationService;
    private final RefundStateService refundStateService;
    private final ReconciliationQueueService reconciliationQueueService;
    private final ObjectMapper objectMapper;

    public WebhookProcessingService(
            PlatformTransactionManager transactionManager,
            PaymentProperties properties,
            PaymentGatewayRegistry gatewayRegistry,
            WebhookEventRepository webhookEventRepository,
            PaymentAttemptRepository attemptRepository,
            PaymentRecordRepository paymentRecordRepository,
            RefundRepository refundRepository,
            ReconciliationWorkRepository reconciliationWorkRepository,
            PaymentOrchestrationService orchestrationService,
            RefundStateService refundStateService,
            ReconciliationQueueService reconciliationQueueService,
            ObjectMapper objectMapper) {
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.gatewayRegistry = gatewayRegistry;
        this.webhookEventRepository = webhookEventRepository;
        this.attemptRepository = attemptRepository;
        this.paymentRecordRepository = paymentRecordRepository;
        this.refundRepository = refundRepository;
        this.reconciliationWorkRepository = reconciliationWorkRepository;
        this.orchestrationService = orchestrationService;
        this.refundStateService = refundStateService;
        this.reconciliationQueueService = reconciliationQueueService;
        this.objectMapper = objectMapper;
    }

    public WebhookReceiptResponse receiveRazorpayWebhook(
            String rawBody,
            String signatureHeader,
            String eventIdHeader) {

        RazorpayPaymentGateway razorpay = gatewayRegistry.getRazorpayGateway();
        if (!razorpay.verifyWebhookSignature(rawBody, signatureHeader)) {
            log.warn("Rejected Razorpay webhook due to invalid or missing signature");
            throw new WebhookSignatureException("Invalid webhook signature");
        }

        return ingestAndProcess(GatewayType.RAZORPAY.name(), rawBody, eventIdHeader);
    }

    public WebhookReceiptResponse receiveSimulatedWebhook(
            String rawBody,
            String signatureHeader,
            String eventIdHeader) {

        SimulatedPaymentGateway sim = gatewayRegistry.getSimulatedGateway()
                .orElseThrow(() -> new GatewayUnavailableException("Simulated payment gateway is not enabled"));
        if (!sim.verifyWebhookSignature(rawBody, signatureHeader)) {
            throw new WebhookSignatureException("Invalid simulated webhook signature");
        }
        return ingestAndProcess(GatewayType.SIMULATED_DEV.name(), rawBody, eventIdHeader);
    }

    public WebhookReceiptResponse ingestAndProcess(String gatewayName, String rawBody, String providerEventId) {
        ParsedWebhook parsed = parseWebhook(gatewayName, rawBody, providerEventId);

        Optional<WebhookEvent> existing = webhookEventRepository.findByGatewayNameAndDedupKey(gatewayName, parsed.dedupKey());
        if (existing.isPresent()) {
            WebhookEvent found = existing.get();
            if (found.getStatus() == WebhookEventStatus.RECEIVED || found.getStatus() == WebhookEventStatus.FAILED) {
                processEvent(found.getId());
            }
            return new WebhookReceiptResponse(true, true, "DUPLICATE_IGNORED", "Duplicate webhook event ignored cleanly");
        }

        UUID savedEventId;
        try {
            savedEventId = txTemplate.execute(status -> {
                WebhookEvent evt = new WebhookEvent();
                evt.setGatewayName(gatewayName);
                evt.setProviderEventId(trimToNull(providerEventId));
                evt.setDedupKey(parsed.dedupKey());
                evt.setEventType(parsed.eventType());
                evt.setGatewayOrderId(parsed.gatewayOrderId());
                evt.setGatewayPaymentId(parsed.gatewayPaymentId());
                evt.setPayloadSha256(parsed.payloadSha256());
                evt.setSanitizedPayload(parsed.sanitizedPayload());
                evt.setSignatureVerified(true);
                evt.setStatus(WebhookEventStatus.RECEIVED);
                evt.setMaxRetries(properties.getWebhookMaxRetries());
                evt.setUpdatedAt(Instant.now());
                return webhookEventRepository.save(evt).getId();
            });
        } catch (DataIntegrityViolationException ex) {
            return new WebhookReceiptResponse(true, true, "DUPLICATE_IGNORED", "Duplicate webhook delivery deduplicated");
        }

        if (savedEventId != null) {
            processEvent(savedEventId);
        }

        WebhookEventStatus finalStatus = webhookEventRepository.findById(savedEventId)
                .map(WebhookEvent::getStatus)
                .orElse(WebhookEventStatus.RECEIVED);

        return new WebhookReceiptResponse(
                true,
                false,
                finalStatus.name(),
                "Webhook event accepted for idempotent processing"
        );
    }

    public void processEvent(UUID webhookEventId) {
        ClaimedEvent claimed = txTemplate.execute(status -> claimEvent(webhookEventId));
        if (claimed == null) {
            return;
        }

        try {
            executeClaimedEvent(claimed);
            txTemplate.executeWithoutResult(status -> markProcessed(webhookEventId, claimed.ignoredOutcome()));
        } catch (Exception ex) {
            log.warn("Webhook event processing error [webhookEventId={}, eventType={}, error={}]",
                    webhookEventId, claimed.eventType(), ex.getMessage());
            txTemplate.executeWithoutResult(status -> markFailed(webhookEventId, ex.getMessage()));
        }
    }

    private record ClaimedEvent(
            UUID id,
            String gatewayName,
            String eventType,
            String gatewayOrderId,
            String gatewayPaymentId,
            String sanitizedPayload,
            boolean alreadyFinalized,
            boolean ignoredOutcome
    ) {}

    private ClaimedEvent claimEvent(UUID webhookEventId) {
        WebhookEvent event = webhookEventRepository.findByIdForUpdate(webhookEventId).orElse(null);
        if (event == null) {
            return null;
        }
        if (event.getStatus() == WebhookEventStatus.PROCESSED
                || event.getStatus() == WebhookEventStatus.IGNORED
                || event.getStatus() == WebhookEventStatus.DEAD_LETTER) {
            return null;
        }
        event.setStatus(WebhookEventStatus.PROCESSING);
        event.setUpdatedAt(Instant.now());
        webhookEventRepository.save(event);

        return new ClaimedEvent(
                event.getId(),
                event.getGatewayName(),
                event.getEventType(),
                event.getGatewayOrderId(),
                event.getGatewayPaymentId(),
                event.getSanitizedPayload(),
                false,
                false
        );
    }

    private void executeClaimedEvent(ClaimedEvent event) throws Exception {
        if (event.eventType() != null && event.eventType().startsWith("refund.")) {
            executeClaimedRefundEvent(event);
            return;
        }
        PaymentAttempt attempt = resolveAttempt(event.gatewayName(), event.gatewayOrderId(), event.gatewayPaymentId());
        if (attempt == null) {
            log.info("Webhook event did not match any local payment_attempt [eventId={}, orderId={}, paymentId={}]",
                    event.id(), event.gatewayOrderId(), event.gatewayPaymentId());
            return;
        }

        PaymentGateway gateway = gatewayRegistry.requireByName(attempt.getGatewayName());

        // Never trust out-of-order payload fields blindly if we can verify authoritatively from gateway API
        GatewayPaymentDetails authoritative = fetchAuthoritativePayment(gateway, event, attempt);
        if (authoritative == null) {
            throw new GatewayUnavailableException("Unable to verify payment details from gateway for webhook event " + event.id());
        }

        if (authoritative.gatewayOrderId() != null && attempt.getGatewayOrderId() != null
                && !authoritative.gatewayOrderId().equals(attempt.getGatewayOrderId())) {
            throw new IllegalStateException("Authoritative payment order mismatch during webhook processing");
        }
        if (authoritative.amountPaise() > 0 && authoritative.amountPaise() != attempt.getAmountPaise()) {
            throw new IllegalStateException("Authoritative payment amount mismatch during webhook processing");
        }
        if (authoritative.currency() != null && !attempt.getCurrency().equalsIgnoreCase(authoritative.currency())) {
            throw new IllegalStateException("Authoritative payment currency mismatch during webhook processing");
        }

        if (authoritative.status() == GatewayPaymentStatus.CAPTURED) {
            orchestrationService.recordCapturedPayment(
                    attempt.getId(),
                    authoritative,
                    null,
                    ActorType.WEBHOOK,
                    null,
                    "WEBHOOK:" + event.eventType()
            );
        } else {
            orchestrationService.recordNonCapturedOutcome(
                    attempt.getId(),
                    authoritative,
                    "Webhook reported status: " + authoritative.status()
            );
        }
    }

    private void executeClaimedRefundEvent(ClaimedEvent event) throws Exception {
        JsonNode root = objectMapper.readTree(event.sanitizedPayload());
        JsonNode refundNode = root.path("refund");
        String gatewayRefundId = textOrNull(refundNode, "id");
        String gatewayPaymentId = textOrNull(refundNode, "payment_id");
        if (gatewayPaymentId == null) {
            gatewayPaymentId = event.gatewayPaymentId();
        }
        String refundReference = textOrNull(refundNode, "refund_reference");

        PaymentGateway gateway = gatewayRegistry.requireByName(event.gatewayName());
        GatewayRefundResult authoritative = fetchAuthoritativeRefund(gateway, event, gatewayRefundId, gatewayPaymentId, refundReference);
        if (authoritative == null) {
            throw new GatewayUnavailableException("Unable to verify refund details from gateway for webhook event " + event.id());
        }

        String finalGatewayRefundId = authoritative.gatewayRefundId() != null ? authoritative.gatewayRefundId() : gatewayRefundId;
        String finalRefundRef = authoritative.refundReferenceNote() != null ? authoritative.refundReferenceNote() : refundReference;
        String finalGatewayPaymentId = authoritative.gatewayPaymentId() != null ? authoritative.gatewayPaymentId() : gatewayPaymentId;

        txTemplate.executeWithoutResult(status -> applyAuthoritativeRefundWebhook(
                event,
                authoritative,
                finalGatewayRefundId,
                finalRefundRef,
                finalGatewayPaymentId
        ));
    }

    private GatewayRefundResult fetchAuthoritativeRefund(
            PaymentGateway gateway,
            ClaimedEvent event,
            String gatewayRefundId,
            String gatewayPaymentId,
            String refundReference) {
        if (!gateway.isAvailable()) {
            throw new GatewayUnavailableException("Gateway unavailable to verify refund webhook event " + event.id());
        }
        if (gatewayRefundId != null) {
            return gateway.fetchRefund(gatewayRefundId);
        }
        if (gatewayPaymentId != null) {
            List<GatewayRefundResult> list = gateway.fetchPaymentRefunds(gatewayPaymentId);
            for (GatewayRefundResult r : list) {
                if (refundReference != null && refundReference.equals(r.refundReferenceNote())) {
                    return r;
                }
            }
            return list.isEmpty() ? null : list.get(0);
        }
        return null;
    }

    private void applyAuthoritativeRefundWebhook(
            ClaimedEvent event,
            GatewayRefundResult authoritative,
            String gatewayRefundId,
            String refundReference,
            String gatewayPaymentId) {

        Optional<Refund> found = Optional.empty();
        if (gatewayRefundId != null) {
            found = refundRepository.findByGatewayProviderAndGatewayRefundId(event.gatewayName(), gatewayRefundId);
        }
        if (found.isEmpty() && refundReference != null) {
            found = refundRepository.findByRefundReference(refundReference);
        }

        WebhookEvent webhookEntity = webhookEventRepository.findById(event.id()).orElse(null);

        if (found.isEmpty()) {
            log.warn("Unmatched gateway refund webhook received [eventId={}, gatewayRefundId={}, gatewayPaymentId={}]",
                    event.id(), gatewayRefundId, gatewayPaymentId);
            if (gatewayPaymentId != null) {
                paymentRecordRepository.findByGatewayNameAndGatewayPaymentId(event.gatewayName(), gatewayPaymentId)
                        .ifPresent(pr -> reconciliationQueueService.openOrUpdateCase(
                                ReconciliationCaseType.UNMATCHED_REFUND_EVENT,
                                pr.getTenant(),
                                pr.getBooking(),
                                null,
                                pr,
                                null,
                                webhookEntity,
                                null,
                                "Gateway reported unknown refund " + gatewayRefundId + " for payment " + gatewayPaymentId
                        ));
            }
            return;
        }

        Refund refund = refundRepository.findByIdForUpdate(found.get().getId()).orElseThrow();
        if (authoritative.amountPaise() > 0 && authoritative.amountPaise() != refund.getAmountPaise()) {
            reconciliationQueueService.openOrUpdateCase(
                    ReconciliationCaseType.GATEWAY_AMOUNT_MISMATCH,
                    refund.getTenant(),
                    refund.getBooking(),
                    null,
                    refund.getPaymentRecord(),
                    refund,
                    webhookEntity,
                    null,
                    "Webhook refund amount mismatch: expected " + refund.getAmountPaise() + ", gateway reported " + authoritative.amountPaise()
            );
            throw new IllegalStateException("Refund amount mismatch for refund " + refund.getRefundReference());
        }

        if (refund.getRefundStatus() == RefundStatus.PROCESSED || refund.getRefundStatus() == RefundStatus.FAILED) {
            // Terminal states must never regress on out-of-order refund.created webhook
            return;
        }

        if (authoritative.status() == GatewayRefundStatus.PROCESSED) {
            refundStateService.transition(
                    refund,
                    RefundStatus.PROCESSED,
                    ActorType.WEBHOOK,
                    null,
                    "Webhook " + event.eventType() + " verified refund processed",
                    gatewayRefundId,
                    null,
                    null,
                    authoritative.processedAt()
            );
            completeActiveRefundWork(refund.getId());
        } else if (authoritative.status() == GatewayRefundStatus.FAILED) {
            refundStateService.transition(
                    refund,
                    RefundStatus.FAILED,
                    ActorType.WEBHOOK,
                    null,
                    "Webhook " + event.eventType() + " reported refund failure",
                    gatewayRefundId,
                    authoritative.failureCode() != null ? authoritative.failureCode() : "GATEWAY_REFUND_FAILED",
                    authoritative.failureReason(),
                    null
            );
            completeActiveRefundWork(refund.getId());
            reconciliationQueueService.openOrUpdateCase(
                    ReconciliationCaseType.AMBIGUOUS_REFUND,
                    refund.getTenant(),
                    refund.getBooking(),
                    null,
                    refund.getPaymentRecord(),
                    refund,
                    webhookEntity,
                    null,
                    truncate("Webhook refund failed: " + authoritative.failureReason(), 500)
            );
        } else {
            if (gatewayRefundId != null && refund.getGatewayRefundId() == null) {
                refund.setGatewayRefundId(gatewayRefundId);
            }
            if (refund.getRefundStatus() == RefundStatus.REQUESTED) {
                refundStateService.transition(
                        refund,
                        RefundStatus.PROCESSING,
                        ActorType.WEBHOOK,
                        null,
                        "Webhook " + event.eventType() + " confirmed refund pending at gateway",
                        gatewayRefundId,
                        null,
                        null,
                        null
                );
            } else {
                refund.setUpdatedAt(Instant.now());
                refundRepository.save(refund);
            }
        }
    }

    private void completeActiveRefundWork(UUID refundId) {
        List<ReconciliationWorkStatus> active = List.of(ReconciliationWorkStatus.PENDING, ReconciliationWorkStatus.PROCESSING);
        for (ReconciliationWorkType type : List.of(ReconciliationWorkType.REFUND_DISPATCH, ReconciliationWorkType.REFUND_RECONCILIATION)) {
            reconciliationWorkRepository.findByWorkTypeAndResourceIdAndStatusIn(type, refundId, active)
                    .ifPresent(w -> {
                        Instant now = Instant.now();
                        w.setStatus(ReconciliationWorkStatus.RESOLVED);
                        w.setResolvedAt(now);
                        w.setClaimToken(null);
                        w.setLeaseOwner(null);
                        w.setLeaseExpiresAt(null);
                        w.setUpdatedAt(now);
                        reconciliationWorkRepository.save(w);
                    });
        }
    }

    private GatewayPaymentDetails fetchAuthoritativePayment(
            PaymentGateway gateway,
            ClaimedEvent event,
            PaymentAttempt attempt) {
        if (event.gatewayPaymentId() != null && gateway.isAvailable()) {
            return gateway.fetchPayment(event.gatewayPaymentId());
        }
        if (attempt.getGatewayOrderId() != null && gateway.isAvailable()) {
            List<GatewayPaymentDetails> payments = gateway.fetchOrderPayments(attempt.getGatewayOrderId());
            return payments.stream()
                    .filter(p -> p.status() == GatewayPaymentStatus.CAPTURED)
                    .findFirst()
                    .orElse(payments.isEmpty() ? null : payments.get(0));
        }
        // If gateway temporarily disabled during unit webhook replay test without live HTTP, throw to trigger retry
        throw new GatewayUnavailableException("Gateway unavailable to verify webhook event " + event.id());
    }

    private PaymentAttempt resolveAttempt(String gatewayName, String orderId, String paymentId) {
        if (orderId != null) {
            Optional<PaymentAttempt> byOrder = attemptRepository.findByGatewayNameAndGatewayOrderId(gatewayName, orderId);
            if (byOrder.isPresent()) {
                return byOrder.get();
            }
        }
        if (paymentId != null) {
            return attemptRepository.findByGatewayNameAndGatewayPaymentId(gatewayName, paymentId).orElse(null);
        }
        return null;
    }

    private void markProcessed(UUID webhookEventId, boolean ignored) {
        webhookEventRepository.findByIdForUpdate(webhookEventId).ifPresent(evt -> {
            Instant now = Instant.now();
            evt.setStatus(ignored ? WebhookEventStatus.IGNORED : WebhookEventStatus.PROCESSED);
            evt.setProcessedAt(now);
            evt.setNextRetryAt(null);
            evt.setLastError(null);
            evt.setUpdatedAt(now);
            webhookEventRepository.save(evt);
        });
    }

    private void markFailed(UUID webhookEventId, String errorMsg) {
        webhookEventRepository.findByIdForUpdate(webhookEventId).ifPresent(evt -> {
            Instant now = Instant.now();
            int nextCount = evt.getRetryCount() + 1;
            evt.setRetryCount(nextCount);
            evt.setLastError(truncate(errorMsg, 1000));
            if (nextCount >= evt.getMaxRetries()) {
                evt.setStatus(WebhookEventStatus.DEAD_LETTER);
                evt.setNextRetryAt(null);
                openDeadLetterCaseIfIdentifiable(evt, errorMsg);
            } else {
                evt.setStatus(WebhookEventStatus.FAILED);
                long backoffSeconds = Math.min(300L, (long) properties.getWebhookRetryDelaySeconds() * (1L << Math.min(nextCount - 1, 4)));
                evt.setNextRetryAt(now.plusSeconds(backoffSeconds));
            }
            evt.setUpdatedAt(now);
            webhookEventRepository.save(evt);
        });
    }

    private void openDeadLetterCaseIfIdentifiable(WebhookEvent evt, String errorMsg) {
        PaymentAttempt attempt = resolveAttempt(evt.getGatewayName(), evt.getGatewayOrderId(), evt.getGatewayPaymentId());
        if (attempt != null) {
            reconciliationQueueService.openOrUpdateCase(
                    ReconciliationCaseType.RETRY_EXHAUSTED,
                    attempt.getTenant(),
                    attempt.getBooking(),
                    attempt,
                    null,
                    null,
                    evt,
                    null,
                    truncate("Webhook exhausted retries: " + errorMsg, 500)
            );
            return;
        }
        if (evt.getGatewayPaymentId() != null) {
            paymentRecordRepository.findByGatewayNameAndGatewayPaymentId(evt.getGatewayName(), evt.getGatewayPaymentId())
                    .ifPresent(pr -> reconciliationQueueService.openOrUpdateCase(
                            ReconciliationCaseType.RETRY_EXHAUSTED,
                            pr.getTenant(),
                            pr.getBooking(),
                            null,
                            pr,
                            null,
                            evt,
                            null,
                            truncate("Webhook exhausted retries: " + errorMsg, 500)
                    ));
        }
    }

    private record ParsedWebhook(
            String eventType,
            String gatewayOrderId,
            String gatewayPaymentId,
            String payloadSha256,
            String sanitizedPayload,
            String dedupKey
    ) {}

    private ParsedWebhook parseWebhook(String gatewayName, String rawBody, String providerEventId) {
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            String eventType = textOrDefault(root, "event", "unknown");
            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
            JsonNode orderEntity = root.path("payload").path("order").path("entity");
            JsonNode refundEntity = root.path("payload").path("refund").path("entity");

            String paymentId = textOrNull(paymentEntity, "id");
            if (paymentId == null) {
                paymentId = textOrNull(refundEntity, "payment_id");
            }
            String orderId = textOrNull(paymentEntity, "order_id");
            if (orderId == null) {
                orderId = textOrNull(orderEntity, "id");
            }
            String refundId = textOrNull(refundEntity, "id");
            String refundRef = textOrNull(refundEntity.path("notes"), "refund_reference");
            if (refundRef == null) {
                refundRef = textOrNull(refundEntity, "receipt");
            }

            String sha256 = HmacSignatureVerifier.sha256Hex(rawBody);
            String cleanProviderId = trimToNull(providerEventId);
            String dedupKey;
            if (cleanProviderId != null) {
                dedupKey = "EVT:" + cleanProviderId;
            } else if (refundId != null && eventType.startsWith("refund.")) {
                dedupKey = eventType + ":RFND:" + refundId;
            } else if (paymentId != null) {
                dedupKey = eventType + ":PAY:" + paymentId;
            } else if (orderId != null) {
                dedupKey = eventType + ":ORD:" + orderId + ":" + sha256.substring(0, 12);
            } else {
                dedupKey = eventType + ":SHA:" + sha256;
            }

            // PII minimization: strip customer email, contact, notes PII before persistence
            ObjectNode sanitized = objectMapper.createObjectNode();
            sanitized.put("event", eventType);
            if (!paymentEntity.isMissingNode()) {
                ObjectNode sp = objectMapper.createObjectNode();
                copyField(paymentEntity, sp, "id");
                copyField(paymentEntity, sp, "order_id");
                copyField(paymentEntity, sp, "amount");
                copyField(paymentEntity, sp, "currency");
                copyField(paymentEntity, sp, "status");
                copyField(paymentEntity, sp, "captured");
                copyField(paymentEntity, sp, "method");
                copyField(paymentEntity, sp, "error_code");
                copyField(paymentEntity, sp, "error_description");
                sanitized.set("payment", sp);
            }
            if (!orderEntity.isMissingNode()) {
                ObjectNode so = objectMapper.createObjectNode();
                copyField(orderEntity, so, "id");
                copyField(orderEntity, so, "amount");
                copyField(orderEntity, so, "currency");
                copyField(orderEntity, so, "status");
                copyField(orderEntity, so, "receipt");
                sanitized.set("order", so);
            }
            if (!refundEntity.isMissingNode()) {
                ObjectNode sr = objectMapper.createObjectNode();
                copyField(refundEntity, sr, "id");
                copyField(refundEntity, sr, "payment_id");
                copyField(refundEntity, sr, "amount");
                copyField(refundEntity, sr, "currency");
                copyField(refundEntity, sr, "status");
                copyField(refundEntity, sr, "receipt");
                copyField(refundEntity, sr, "error_code");
                copyField(refundEntity, sr, "error_description");
                if (refundRef != null) {
                    sr.put("refund_reference", refundRef);
                }
                sanitized.set("refund", sr);
            }

            return new ParsedWebhook(
                    eventType,
                    orderId,
                    paymentId,
                    sha256,
                    objectMapper.writeValueAsString(sanitized),
                    dedupKey
            );
        } catch (Exception ex) {
            throw new IllegalArgumentException("Malformed webhook JSON payload", ex);
        }
    }

    private void copyField(JsonNode src, ObjectNode dest, String field) {
        if (src.has(field) && !src.get(field).isNull()) {
            dest.set(field, src.get(field));
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode val = node.path(field);
        return (val.isMissingNode() || val.isNull() || val.asText().isBlank()) ? null : val.asText();
    }

    private static String textOrDefault(JsonNode node, String field, String fallback) {
        String v = textOrNull(node, field);
        return v != null ? v : fallback;
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
