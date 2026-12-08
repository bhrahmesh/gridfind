package com.grydfynd.payment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.security.UserPrincipal;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.documents.DocumentGenerationWorker;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.dto.BookingPaymentStatusResponse;
import com.grydfynd.payment.dto.WebhookReceiptResponse;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.exception.GatewayUnavailableException;
import com.grydfynd.payment.gateway.GatewayPaymentDetails;
import com.grydfynd.payment.gateway.GatewayPaymentStatus;
import com.grydfynd.payment.gateway.GatewayRefundStatus;
import com.grydfynd.payment.gateway.PaymentGatewayRegistry;
import com.grydfynd.payment.gateway.SimulatedPaymentGateway;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.repository.RefundRepository;
import com.grydfynd.payment.service.PaymentOrchestrationService;
import com.grydfynd.payment.service.WebhookProcessingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Isolated dev/test-only controller for exercising the simulated checkout flow in browser E2E.
 * Physically excluded from non-dev/test profiles and rejects requests unless
 * {@code grydfynd.payment.simulated-gateway-enabled=true}.
 */
@RestController
@Profile({"dev", "test"})
@RequestMapping("/api/v1/payments/simulated")
public class SimulatedGatewayController {

    private final PaymentGatewayRegistry gatewayRegistry;
    private final BookingDetailsRepository bookingDetailsRepository;
    private final InventoryReservationRepository reservationRepository;
    private final ReservationAuditEventRepository auditRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final RefundRepository refundRepository;
    private final PaymentOrchestrationService orchestrationService;
    private final WebhookProcessingService webhookProcessingService;
    private final DocumentGenerationWorker documentGenerationWorker;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    public SimulatedGatewayController(
            PaymentGatewayRegistry gatewayRegistry,
            BookingDetailsRepository bookingDetailsRepository,
            InventoryReservationRepository reservationRepository,
            ReservationAuditEventRepository auditRepository,
            PaymentAttemptRepository attemptRepository,
            RefundRepository refundRepository,
            PaymentOrchestrationService orchestrationService,
            WebhookProcessingService webhookProcessingService,
            DocumentGenerationWorker documentGenerationWorker,
            ObjectMapper objectMapper,
            Environment environment) {
        this.gatewayRegistry = gatewayRegistry;
        this.bookingDetailsRepository = bookingDetailsRepository;
        this.reservationRepository = reservationRepository;
        this.auditRepository = auditRepository;
        this.attemptRepository = attemptRepository;
        this.refundRepository = refundRepository;
        this.orchestrationService = orchestrationService;
        this.webhookProcessingService = webhookProcessingService;
        this.documentGenerationWorker = documentGenerationWorker;
        this.objectMapper = objectMapper;
        this.environment = environment;
    }

    public record SimulatedOutcomeRequest(
            @NotNull UUID bookingId,
            @NotNull UUID attemptId,
            @NotBlank String outcome, // CAPTURED, AUTHORIZED, FAILED, DELAYED_WEBHOOK_CAPTURE
            String method
    ) {}

    public record SimulatedOutcomeResponse(
            String gatewayName,
            String gatewayOrderId,
            String gatewayPaymentId,
            String gatewaySignature,
            String simulatedStatus,
            boolean webhookDelivered
    ) {}

    @PostMapping("/complete")
    public ResponseEntity<SimulatedOutcomeResponse> executeSimulatedOutcome(
            @Valid @RequestBody SimulatedOutcomeRequest request,
            @AuthenticationPrincipal UserPrincipal principal) throws Exception {

        SimulatedPaymentGateway sim = requireSimGateway();
        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(principal.getId())) {
            throw new AccessDeniedException("Access denied: This booking does not belong to you.");
        }

        PaymentAttempt attempt = attemptRepository.findById(request.attemptId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment attempt not found"));
        if (!attempt.getBooking().getId().equals(booking.getId()) || !attempt.isSimulated()) {
            throw new IllegalArgumentException("Invalid simulated payment attempt for booking");
        }

        String outcome = request.outcome().trim().toUpperCase();
        return switch (outcome) {
            case "CAPTURED" -> {
                GatewayPaymentDetails details = sim.simulatePaymentOutcome(
                        attempt.getGatewayOrderId(),
                        attempt.getAmountPaise(),
                        attempt.getCurrency(),
                        GatewayPaymentStatus.CAPTURED,
                        request.method(),
                        null,
                        null
                );
                String sig = sim.signSimulatedCheckout(attempt.getGatewayOrderId(), details.gatewayPaymentId());
                yield ResponseEntity.ok(new SimulatedOutcomeResponse(
                        sim.gatewayName(),
                        attempt.getGatewayOrderId(),
                        details.gatewayPaymentId(),
                        sig,
                        "CAPTURED",
                        false
                ));
            }
            case "AUTHORIZED" -> {
                GatewayPaymentDetails details = sim.simulatePaymentOutcome(
                        attempt.getGatewayOrderId(),
                        attempt.getAmountPaise(),
                        attempt.getCurrency(),
                        GatewayPaymentStatus.AUTHORIZED,
                        request.method(),
                        null,
                        null
                );
                String sig = sim.signSimulatedCheckout(attempt.getGatewayOrderId(), details.gatewayPaymentId());
                yield ResponseEntity.ok(new SimulatedOutcomeResponse(
                        sim.gatewayName(),
                        attempt.getGatewayOrderId(),
                        details.gatewayPaymentId(),
                        sig,
                        "AUTHORIZED",
                        false
                ));
            }
            case "FAILED" -> {
                GatewayPaymentDetails details = sim.simulatePaymentOutcome(
                        attempt.getGatewayOrderId(),
                        attempt.getAmountPaise(),
                        attempt.getCurrency(),
                        GatewayPaymentStatus.FAILED,
                        request.method(),
                        "SIM_CARD_DECLINED",
                        "Simulated payment failure: card declined by issuer"
                );
                String sig = sim.signSimulatedCheckout(attempt.getGatewayOrderId(), details.gatewayPaymentId());
                yield ResponseEntity.ok(new SimulatedOutcomeResponse(
                        sim.gatewayName(),
                        attempt.getGatewayOrderId(),
                        details.gatewayPaymentId(),
                        sig,
                        "FAILED",
                        false
                ));
            }
            case "DELAYED_WEBHOOK_CAPTURE" -> {
                GatewayPaymentDetails details = sim.simulatePaymentOutcome(
                        attempt.getGatewayOrderId(),
                        attempt.getAmountPaise(),
                        attempt.getCurrency(),
                        GatewayPaymentStatus.CAPTURED,
                        request.method(),
                        null,
                        null
                );
                String payload = buildWebhookPayload("payment.captured", details);
                String webhookSig = sim.signSimulatedWebhook(payload);
                WebhookReceiptResponse receipt = webhookProcessingService.receiveSimulatedWebhook(
                        payload,
                        webhookSig,
                        "sim_evt_" + UUID.randomUUID()
                );
                yield ResponseEntity.ok(new SimulatedOutcomeResponse(
                        sim.gatewayName(),
                        attempt.getGatewayOrderId(),
                        details.gatewayPaymentId(),
                        null,
                        receipt.status(),
                        true
                ));
            }
            default -> throw new IllegalArgumentException("Unsupported simulated outcome: " + request.outcome());
        };
    }

    /**
     * Test-profile-only endpoint allowing Playwright E2E to force hold expiry cleanly
     * before dispatching a simulated late webhook without sleeping 15 minutes.
     */
    @PostMapping("/test-expire/{bookingId}")
    @Transactional
    public ResponseEntity<BookingPaymentStatusResponse> forceExpireForE2eTest(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireSimGateway();
        boolean isTestProfile = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("test"));
        if (!isTestProfile) {
            throw new AccessDeniedException("Force expiry helper is available only in test profile.");
        }

        BookingDetails booking = bookingDetailsRepository.findByIdWithFullDetails(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(principal.getId())) {
            throw new AccessDeniedException("Access denied");
        }

        InventoryReservation reservation = reservationRepository
                .findByIdForUpdate(booking.getReservation().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

        if (reservation.getReservationStatus() == ReservationStatus.HELD
                || reservation.getReservationStatus() == ReservationStatus.PAYMENT_PENDING) {
            ReservationStatus prev = reservation.getReservationStatus();
            reservation.setReservationStatus(ReservationStatus.EXPIRED);
            reservation.setExpiresAt(null);
            reservation.setPaymentDeadlineAt(null);
            reservation.setUpdatedAt(Instant.now());
            reservationRepository.save(reservation);

            ReservationAuditEvent event = new ReservationAuditEvent();
            event.setReservation(reservation);
            event.setPreviousStatus(prev.name());
            event.setNewStatus(ReservationStatus.EXPIRED.name());
            event.setActorType(ActorType.SYSTEM);
            event.setReason("E2E simulated test expiry");
            auditRepository.save(event);
        }

        return ResponseEntity.ok(orchestrationService.getBookingPaymentStatus(bookingId, principal.getId()));
    }

    public record SimulatedRefundModeRequest(@NotBlank String nextStatus) {}

    @PostMapping("/test-next-refund-mode")
    public ResponseEntity<Map<String, String>> setNextSimulatedRefundMode(
            @Valid @RequestBody SimulatedRefundModeRequest request) {
        SimulatedPaymentGateway sim = requireSimGateway();
        GatewayRefundStatus mode = GatewayRefundStatus.valueOf(request.nextStatus().trim().toUpperCase());
        sim.setNextSimulatedRefundOutcome(mode);
        return ResponseEntity.ok(Map.of("nextSimulatedRefundStatus", mode.name()));
    }

    @PostMapping("/test-fail-next-doc")
    public ResponseEntity<Map<String, String>> failNextDocumentGenerationOnce() {
        requireSimGateway();
        documentGenerationWorker.simulateNextFailureOnce();
        return ResponseEntity.ok(Map.of("nextDocFailureSimulated", "true"));
    }

    @PostMapping("/test-refund-webhook/{refundId}")
    public ResponseEntity<WebhookReceiptResponse> simulateRefundWebhook(
            @PathVariable UUID refundId,
            @RequestParam(defaultValue = "PROCESSED") String targetStatus) throws Exception {
        SimulatedPaymentGateway sim = requireSimGateway();
        Refund refund = refundRepository.findByIdWithDetails(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund not found: " + refundId));
        if (refund.getGatewayRefundId() == null) {
            throw new IllegalStateException("Refund has no gatewayRefundId yet.");
        }
        GatewayRefundStatus status = GatewayRefundStatus.valueOf(targetStatus.trim().toUpperCase());
        String failCode = status == GatewayRefundStatus.FAILED ? "SIM_WEBHOOK_FAILED" : null;
        String failReason = status == GatewayRefundStatus.FAILED ? "Simulated webhook refund failure" : null;
        var updated = sim.updateSimulatedRefundStatus(refund.getGatewayRefundId(), status, failCode, failReason);

        String eventType = switch (status) {
            case PROCESSED -> "refund.processed";
            case FAILED -> "refund.failed";
            default -> "refund.created";
        };
        Map<String, Object> refundEntity = new LinkedHashMap<>();
        refundEntity.put("id", updated.gatewayRefundId());
        refundEntity.put("payment_id", updated.gatewayPaymentId());
        refundEntity.put("amount", updated.amountPaise());
        refundEntity.put("currency", updated.currency());
        refundEntity.put("status", status.name().toLowerCase());
        refundEntity.put("notes", Map.of("refund_reference", refund.getRefundReference()));
        if (failCode != null) refundEntity.put("error_code", failCode);
        if (failReason != null) refundEntity.put("error_description", failReason);

        String rawPayload = objectMapper.writeValueAsString(Map.of(
                "event", eventType,
                "payload", Map.of("refund", Map.of("entity", refundEntity))
        ));
        String signature = sim.signSimulatedWebhook(rawPayload);
        return ResponseEntity.ok(webhookProcessingService.receiveSimulatedWebhook(
                rawPayload, signature, "sim-evt-" + UUID.randomUUID()
        ));
    }

    private SimulatedPaymentGateway requireSimGateway() {
        return gatewayRegistry.getSimulatedGateway()
                .orElseThrow(() -> new GatewayUnavailableException("Simulated payment gateway is disabled."));
    }

    private String buildWebhookPayload(String eventType, GatewayPaymentDetails details) throws Exception {
        Map<String, Object> paymentEntity = new LinkedHashMap<>();
        paymentEntity.put("id", details.gatewayPaymentId());
        paymentEntity.put("order_id", details.gatewayOrderId());
        paymentEntity.put("amount", details.amountPaise());
        paymentEntity.put("currency", details.currency());
        paymentEntity.put("status", "captured");
        paymentEntity.put("captured", true);
        paymentEntity.put("method", details.method());

        Map<String, Object> payload = Map.of("payment", Map.of("entity", paymentEntity));
        Map<String, Object> root = Map.of("event", eventType, "payload", payload);
        return objectMapper.writeValueAsString(root);
    }
}
