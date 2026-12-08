package com.grydfynd.payment.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.enums.GatewayType;
import com.grydfynd.payment.exception.GatewayRejectedException;
import com.grydfynd.payment.exception.GatewayTimeoutException;
import com.grydfynd.payment.exception.GatewayUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/**
 * Production-compatible Razorpay Orders/Payments REST adapter and HMAC-SHA256 verifier.
 * Never logs key secrets or webhook secrets.
 */
@Component
public class RazorpayPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentGateway.class);

    private final PaymentProperties properties;
    private final ObjectMapper objectMapper;

    public RazorpayPaymentGateway(PaymentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String gatewayName() {
        return GatewayType.RAZORPAY.name();
    }

    @Override
    public boolean isSimulated() {
        return false;
    }

    @Override
    public boolean isAvailable() {
        PaymentProperties.Razorpay cfg = properties.getRazorpay();
        return properties.isGatewayEnabled()
                && cfg != null
                && !isBlank(cfg.getKeyId())
                && !isBlank(cfg.getKeySecret())
                && !isBlank(cfg.getWebhookSecret());
    }

    @Override
    public String publicCheckoutKey() {
        if (!isAvailable()) {
            throw new GatewayUnavailableException("Razorpay gateway is disabled or not configured.");
        }
        return properties.getRazorpay().getKeyId();
    }

    @Override
    public GatewayOrderResult createOrder(GatewayCreateOrderCommand command) {
        ensureConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", command.amountPaise());
        body.put("currency", command.currency());
        body.put("receipt", truncate(command.bookingReference(), 40));
        if (command.notes() != null && !command.notes().isEmpty()) {
            body.put("notes", command.notes());
        }

        try {
            String responseBody = buildClient()
                    .post()
                    .uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            String orderId = textOrNull(root, "id");
            if (isBlank(orderId)) {
                throw new GatewayRejectedException("Razorpay create order response missing order id");
            }
            int amount = root.path("amount").asInt(command.amountPaise());
            String currency = textOrDefault(root, "currency", command.currency());
            String status = textOrDefault(root, "status", "created");
            String receipt = textOrNull(root, "receipt");
            long createdAtEpoch = root.path("created_at").asLong(Instant.now().getEpochSecond());

            return new GatewayOrderResult(
                    gatewayName(),
                    orderId,
                    amount,
                    currency,
                    status,
                    receipt,
                    Instant.ofEpochSecond(createdAtEpoch)
            );
        } catch (Exception ex) {
            throw translateGatewayException("order creation", command.attemptId(), ex);
        }
    }

    @Override
    public GatewayPaymentDetails fetchPayment(String gatewayPaymentId) {
        ensureConfigured();
        try {
            String responseBody = buildClient()
                    .get()
                    .uri("/payments/{paymentId}", gatewayPaymentId)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            return mapPaymentNode(root);
        } catch (Exception ex) {
            throw translateGatewayException("payment lookup", null, ex);
        }
    }

    @Override
    public List<GatewayPaymentDetails> fetchOrderPayments(String gatewayOrderId) {
        ensureConfigured();
        try {
            String responseBody = buildClient()
                    .get()
                    .uri("/orders/{orderId}/payments", gatewayOrderId)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode items = root.path("items");
            if (!items.isArray()) {
                return List.of();
            }
            List<GatewayPaymentDetails> result = new ArrayList<>();
            for (JsonNode item : items) {
                result.add(mapPaymentNode(item));
            }
            return result;
        } catch (Exception ex) {
            throw translateGatewayException("order payments lookup", null, ex);
        }
    }

    @Override
    public GatewayRefundResult createRefund(GatewayRefundCommand command) {
        ensureConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", command.amountPaise());
        if (!isBlank(command.refundReference())) {
            body.put("receipt", truncate(command.refundReference(), 40));
        }
        Map<String, String> mergedNotes = new LinkedHashMap<>();
        if (command.notes() != null) {
            mergedNotes.putAll(command.notes());
        }
        if (!isBlank(command.refundReference())) {
            mergedNotes.put("refund_reference", command.refundReference());
        }
        if (command.refundId() != null) {
            mergedNotes.put("refund_id", command.refundId().toString());
        }
        if (!mergedNotes.isEmpty()) {
            body.put("notes", mergedNotes);
        }

        try {
            String responseBody = buildClient()
                    .post()
                    .uri("/payments/{paymentId}/refund", command.gatewayPaymentId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            GatewayRefundResult result = mapRefundNode(root, command.refundReference());
            if (isBlank(result.gatewayRefundId())) {
                throw new GatewayRejectedException("Razorpay create refund response missing refund id");
            }
            return result;
        } catch (Exception ex) {
            throw translateGatewayException("refund creation", command.refundId(), ex);
        }
    }

    @Override
    public GatewayRefundResult fetchRefund(String gatewayRefundId) {
        ensureConfigured();
        try {
            String responseBody = buildClient()
                    .get()
                    .uri("/refunds/{refundId}", gatewayRefundId)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            return mapRefundNode(root, null);
        } catch (Exception ex) {
            throw translateGatewayException("refund lookup", null, ex);
        }
    }

    @Override
    public List<GatewayRefundResult> fetchPaymentRefunds(String gatewayPaymentId) {
        ensureConfigured();
        try {
            String responseBody = buildClient()
                    .get()
                    .uri("/payments/{paymentId}/refunds", gatewayPaymentId)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode items = root.path("items");
            if (!items.isArray()) {
                return List.of();
            }
            List<GatewayRefundResult> result = new ArrayList<>();
            for (JsonNode item : items) {
                result.add(mapRefundNode(item, null));
            }
            return result;
        } catch (Exception ex) {
            throw translateGatewayException("payment refunds lookup", null, ex);
        }
    }

    private GatewayRefundResult mapRefundNode(JsonNode node, String fallbackReference) {
        String id = textOrNull(node, "id");
        String paymentId = textOrNull(node, "payment_id");
        int amount = node.path("amount").asInt(0);
        String currency = textOrDefault(node, "currency", "INR");
        String rawStatus = textOrDefault(node, "status", "unknown").toUpperCase(Locale.ROOT);
        GatewayRefundStatus status = switch (rawStatus) {
            case "PROCESSED" -> GatewayRefundStatus.PROCESSED;
            case "PENDING" -> GatewayRefundStatus.PENDING;
            case "FAILED" -> GatewayRefundStatus.FAILED;
            default -> GatewayRefundStatus.UNKNOWN;
        };
        String failureCode = textOrNull(node, "error_code");
        String failureReason = textOrNull(node, "error_description");
        if (failureReason == null) {
            failureReason = textOrNull(node, "failure_reason");
        }
        long createdEpoch = node.path("created_at").asLong(0);
        Instant processedAt = (status == GatewayRefundStatus.PROCESSED)
                ? (createdEpoch > 0 ? Instant.ofEpochSecond(createdEpoch) : Instant.now())
                : null;
        String noteRef = textOrNull(node.path("notes"), "refund_reference");
        if (noteRef == null) {
            noteRef = textOrNull(node, "receipt");
        }
        if (noteRef == null) {
            noteRef = fallbackReference;
        }
        return new GatewayRefundResult(
                gatewayName(),
                id,
                paymentId,
                amount,
                currency,
                status,
                failureCode,
                failureReason,
                processedAt,
                noteRef,
                sanitizeRefundNode(node)
        );
    }

    private String sanitizeRefundNode(JsonNode node) {
        try {
            ObjectNode sanitized = objectMapper.createObjectNode();
            copyIfPresent(node, sanitized, "id");
            copyIfPresent(node, sanitized, "payment_id");
            copyIfPresent(node, sanitized, "amount");
            copyIfPresent(node, sanitized, "currency");
            copyIfPresent(node, sanitized, "status");
            copyIfPresent(node, sanitized, "receipt");
            copyIfPresent(node, sanitized, "speed_processed");
            copyIfPresent(node, sanitized, "speed_requested");
            copyIfPresent(node, sanitized, "error_code");
            copyIfPresent(node, sanitized, "error_description");
            copyIfPresent(node, sanitized, "created_at");
            return objectMapper.writeValueAsString(sanitized);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private RuntimeException translateGatewayException(String op, UUID attemptId, Exception ex) {
        if (ex instanceof GatewayRejectedException || ex instanceof GatewayTimeoutException || ex instanceof GatewayUnavailableException) {
            return (RuntimeException) ex;
        }
        if (isTimeout(ex)) {
            log.warn("Razorpay {} timed out [attemptId={}]", op, attemptId);
            return new GatewayTimeoutException("Razorpay " + op + " timed out", ex);
        }
        if (ex instanceof HttpClientErrorException clientEx) {
            log.warn("Razorpay rejected {} [attemptId={}, httpStatus={}]", op, attemptId, clientEx.getStatusCode().value());
            return new GatewayRejectedException("Razorpay rejected " + op + " (" + clientEx.getStatusCode().value() + ")", ex);
        }
        if (ex instanceof HttpServerErrorException serverEx) {
            log.warn("Razorpay unavailable during {} [attemptId={}, httpStatus={}]", op, attemptId, serverEx.getStatusCode().value());
            return new GatewayUnavailableException("Razorpay unavailable during " + op + " (" + serverEx.getStatusCode().value() + ")", ex);
        }
        if (ex instanceof ResourceAccessException) {
            log.warn("Razorpay unreachable during {} [attemptId={}]", op, attemptId);
            return new GatewayUnavailableException("Razorpay gateway unreachable during " + op, ex);
        }
        return new GatewayUnavailableException("Unexpected Razorpay error during " + op, ex);
    }

    @Override
    public boolean verifyCheckoutSignature(String gatewayOrderId, String gatewayPaymentId, String signature) {
        PaymentProperties.Razorpay cfg = properties.getRazorpay();
        if (cfg == null || isBlank(cfg.getKeySecret())) {
            return false;
        }
        return HmacSignatureVerifier.verifyCheckoutSignature(gatewayOrderId, gatewayPaymentId, signature, cfg.getKeySecret());
    }

    @Override
    public boolean verifyWebhookSignature(String rawPayload, String signatureHeader) {
        PaymentProperties.Razorpay cfg = properties.getRazorpay();
        if (cfg == null || isBlank(cfg.getWebhookSecret())) {
            return false;
        }
        return HmacSignatureVerifier.verifyWebhookSignature(rawPayload, signatureHeader, cfg.getWebhookSecret());
    }

    private GatewayPaymentDetails mapPaymentNode(JsonNode node) {
        String id = textOrNull(node, "id");
        String orderId = textOrNull(node, "order_id");
        int amount = node.path("amount").asInt(0);
        String currency = textOrDefault(node, "currency", "INR");
        String rawStatus = textOrDefault(node, "status", "unknown").toUpperCase(Locale.ROOT);
        GatewayPaymentStatus status = mapStatus(rawStatus, node.path("captured").asBoolean(false));
        String method = textOrNull(node, "method");
        String errorCode = textOrNull(node, "error_code");
        String errorDescription = textOrNull(node, "error_description");
        long createdEpoch = node.path("created_at").asLong(0);
        Instant capturedAt = (status == GatewayPaymentStatus.CAPTURED && createdEpoch > 0)
                ? Instant.ofEpochSecond(createdEpoch)
                : (status == GatewayPaymentStatus.CAPTURED ? Instant.now() : null);

        return new GatewayPaymentDetails(
                gatewayName(),
                id,
                orderId,
                amount,
                currency,
                status,
                method,
                errorCode,
                errorDescription,
                capturedAt,
                sanitizePaymentNode(node)
        );
    }

    private GatewayPaymentStatus mapStatus(String rawStatus, boolean capturedFlag) {
        return switch (rawStatus) {
            case "CAPTURED" -> GatewayPaymentStatus.CAPTURED;
            case "AUTHORIZED" -> capturedFlag ? GatewayPaymentStatus.CAPTURED : GatewayPaymentStatus.AUTHORIZED;
            case "CREATED" -> GatewayPaymentStatus.CREATED;
            case "REFUNDED" -> GatewayPaymentStatus.REFUNDED;
            case "FAILED" -> GatewayPaymentStatus.FAILED;
            default -> GatewayPaymentStatus.UNKNOWN;
        };
    }

    private String sanitizePaymentNode(JsonNode node) {
        try {
            ObjectNode sanitized = objectMapper.createObjectNode();
            copyIfPresent(node, sanitized, "id");
            copyIfPresent(node, sanitized, "order_id");
            copyIfPresent(node, sanitized, "amount");
            copyIfPresent(node, sanitized, "currency");
            copyIfPresent(node, sanitized, "status");
            copyIfPresent(node, sanitized, "captured");
            copyIfPresent(node, sanitized, "method");
            copyIfPresent(node, sanitized, "error_code");
            copyIfPresent(node, sanitized, "error_description");
            copyIfPresent(node, sanitized, "created_at");
            return objectMapper.writeValueAsString(sanitized);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private void copyIfPresent(JsonNode source, ObjectNode target, String field) {
        if (source.has(field) && !source.get(field).isNull()) {
            target.set(field, source.get(field));
        }
    }

    private RestClient buildClient() {
        PaymentProperties.Razorpay cfg = properties.getRazorpay();
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(cfg.getConnectTimeoutMs());
        rf.setReadTimeout(cfg.getReadTimeoutMs());
        String rawCreds = cfg.getKeyId() + ":" + cfg.getKeySecret();
        String basicToken = Base64.getEncoder().encodeToString(rawCreds.getBytes(StandardCharsets.UTF_8));
        String baseUrl = cfg.getBaseUrl().endsWith("/")
                ? cfg.getBaseUrl().substring(0, cfg.getBaseUrl().length() - 1)
                : cfg.getBaseUrl();
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(rf)
                .defaultHeader("Authorization", "Basic " + basicToken)
                .build();
    }

    private void ensureConfigured() {
        if (!isAvailable()) {
            throw new GatewayUnavailableException("Razorpay gateway is disabled or missing credentials.");
        }
    }

    private boolean isTimeout(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException || cursor instanceof HttpTimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode val = node.path(field);
        return (val.isMissingNode() || val.isNull() || val.asText().isBlank()) ? null : val.asText();
    }

    private static String textOrDefault(JsonNode node, String field, String fallback) {
        String v = textOrNull(node, field);
        return v != null ? v : fallback;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
