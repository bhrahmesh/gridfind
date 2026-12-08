package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.PaymentAttempt;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.WebhookEvent;
import com.grydfynd.payment.enums.BookingPaymentOutcome;
import com.grydfynd.payment.enums.PaymentAttemptStatus;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.enums.WebhookEventStatus;
import com.grydfynd.payment.gateway.HmacSignatureVerifier;
import com.grydfynd.payment.repository.PaymentAttemptRepository;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.WebhookEventRepository;
import com.grydfynd.payment.service.PaymentRecoveryScheduler;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.entity.TenantMembership;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.*;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentGatewayWireMockIntegrationTest {

    private static final String KEY_ID = "rzp_test_wm_key";
    private static final String KEY_SECRET = "rzp_test_wm_secret_123456";
    private static final String WEBHOOK_SECRET = "rzp_test_wm_wh_secret_123456";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void overrideGatewayProps(DynamicPropertyRegistry registry) {
        registry.add("grydfynd.payment.gateway-enabled", () -> "true");
        registry.add("grydfynd.payment.simulated-gateway-enabled", () -> "false");
        registry.add("grydfynd.payment.razorpay.base-url", () -> wireMock.baseUrl());
        registry.add("grydfynd.payment.razorpay.key-id", () -> KEY_ID);
        registry.add("grydfynd.payment.razorpay.key-secret", () -> KEY_SECRET);
        registry.add("grydfynd.payment.razorpay.webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("grydfynd.payment.razorpay.connect-timeout-ms", () -> "500");
        registry.add("grydfynd.payment.razorpay.read-timeout-ms", () -> "600");
        registry.add("grydfynd.payment.max-payment-pending-extension-minutes", () -> "5");
        registry.add("grydfynd.payment.payment-order-validity-minutes", () -> "5");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private BookingHoldService holdService;
    @Autowired private BookingDetailsRepository bookingDetailsRepository;
    @Autowired private InventoryReservationRepository reservationRepository;
    @Autowired private PaymentAttemptRepository attemptRepository;
    @Autowired private PaymentRecordRepository paymentRecordRepository;
    @Autowired private WebhookEventRepository webhookEventRepository;
    @Autowired private PaymentRecoveryScheduler recoveryScheduler;

    private User customerA;
    private Ground ground;
    private LocalDate openDay;
    private String tokA;
    private String tokB;

    @BeforeEach
    void setUp() {
        wireMock.resetAll();
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("wm-own-" + sfx + "@test.in", "WM Owner", Set.of(RoleType.VENUE_OWNER));
        customerA = createUser("wm-ca-" + sfx + "@test.in", "Player A", Set.of(RoleType.CUSTOMER));
        User customerB = createUser("wm-cb-" + sfx + "@test.in", "Player B", Set.of(RoleType.CUSTOMER));

        Tenant tenant = tenantRepository.save(new Tenant(owner, "WM Arena " + sfx, "wm@test.in", null, "Mumbai", "Maharashtra"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));

        Venue venue = venueRepository.save(new Venue(
                tenant, "WM Turf " + sfx, "wm-" + sfx, "Desc",
                "Street 1", null, "Mumbai", "Maharashtra", "400001",
                null, null, null, null, "Asia/Kolkata"
        ));

        Sport sport = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        ground = groundRepository.save(new Ground(venue, tenant, sport, "Court 1 " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 10));

        openDay = LocalDate.now(IST).plusDays(7);
        while (openDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            openDay = openDay.plusDays(1);
        }
        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }

        pricingRuleRepository.save(new PricingRule(
                ground, sport, "Standard 1500", PricingRuleType.REGULAR, null,
                LocalTime.of(6, 0), LocalTime.of(22, 0), 150000, 0
        ));

        tokA = jwtService.generateAccessToken(customerA);
        tokB = jwtService.generateAccessToken(customerB);
    }

    @Test
    void orderCreation_validAndUnauthorizedAndExpired_andIdempotency_andBoundedDeadline() throws Exception {
        BookingDetails hold = createHoldFor(customerA, 8);
        String orderId = "order_wm_" + UUID.randomUUID().toString().substring(0, 8);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/orders"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","amount":150000,"currency":"INR","status":"created","receipt":"%s","created_at":1733050000}
                                """.formatted(orderId, hold.getBookingReference()))));

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokB)
                        .header("Idempotency-Key", "unauth-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isForbidden());

        MvcResult r1 = mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "order-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gatewayName").value("RAZORPAY"))
                .andExpect(jsonPath("$.simulated").value(false))
                .andExpect(jsonPath("$.gatewayOrderId").value(orderId))
                .andExpect(jsonPath("$.amountPaise").value(150000))
                .andExpect(jsonPath("$.bookingStatus").value("PAYMENT_PENDING"))
                .andReturn();

        JsonNode n1 = objectMapper.readTree(r1.getResponse().getContentAsString());
        UUID attemptId = UUID.fromString(n1.path("attemptId").asText());

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "order-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attemptId").value(attemptId.toString()))
                .andExpect(jsonPath("$.gatewayOrderId").value(orderId));

        wireMock.verify(1, postRequestedFor(urlEqualTo("/orders")));

        InventoryReservation afterOrder = reservationRepository.findById(hold.getReservation().getId()).orElseThrow();
        assertThat(afterOrder.getReservationStatus()).isEqualTo(ReservationStatus.PAYMENT_PENDING);
        assertThat(afterOrder.getPaymentDeadlineAt()).isNotNull();
        assertThat(afterOrder.getPaymentDeadlineAt())
                .isBeforeOrEqualTo(afterOrder.getOriginalExpiresAt().plusSeconds(5 * 60L));

        BookingDetails expiredHold = createHoldFor(customerA, 10);
        InventoryReservation expiredRes = reservationRepository.findById(expiredHold.getReservation().getId()).orElseThrow();
        expiredRes.setExpiresAt(Instant.now().minusSeconds(60));
        reservationRepository.save(expiredRes);

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "exp-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", expiredHold.getId()))))
                .andExpect(status().isConflict());
    }

    @Test
    void orderCreation_timeoutMarksAmbiguous_andRecoveryReconciles() throws Exception {
        BookingDetails hold = createHoldFor(customerA, 9);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/orders"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withFixedDelay(1200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"order_delayed\"}")));

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "timeout-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isGatewayTimeout());

        PaymentAttempt ambiguous = attemptRepository.findByBookingIdAndIdempotencyKey(hold.getId(), "timeout-k1").orElseThrow();
        assertThat(ambiguous.getStatus()).isEqualTo(PaymentAttemptStatus.AMBIGUOUS);
        assertThat(ambiguous.getFailureCode()).isEqualTo("GATEWAY_TIMEOUT");

        String orderId = "order_rec_" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "pay_rec_" + UUID.randomUUID().toString().substring(0, 8);
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/orders"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","amount":150000,"currency":"INR","status":"created"}
                                """.formatted(orderId))));

        MvcResult created = mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "rec-k2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID attempt2Id = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsString()).path("attemptId").asText());

        PaymentAttempt attempt2 = attemptRepository.findById(attempt2Id).orElseThrow();
        attempt2.setStatus(PaymentAttemptStatus.AMBIGUOUS);
        attempt2.setNextRecoveryAt(Instant.now().minusSeconds(5));
        attemptRepository.save(attempt2);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/orders/" + orderId + "/payments"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"items":[{"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"captured","captured":true,"method":"upi","created_at":1733050100}]}
                                """.formatted(paymentId, orderId))));

        recoveryScheduler.recoverPendingWork();

        InventoryReservation confirmed = reservationRepository.findById(hold.getReservation().getId()).orElseThrow();
        assertThat(confirmed.getReservationStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        List<PaymentRecord> payments = paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(hold.getId());
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0).getVerificationType()).isEqualTo(PaymentVerificationType.GATEWAY_VERIFIED);
        assertThat(payments.get(0).getGatewayPaymentId()).isEqualTo(paymentId);
    }

    @Test
    void verification_checksSignature_order_amount_currency_authorizedVsCaptured_andDuplicateIdempotency() throws Exception {
        BookingDetails hold = createHoldFor(customerA, 11);
        String orderId = "order_ver_" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "pay_ver_" + UUID.randomUUID().toString().substring(0, 8);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/orders"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","amount":150000,"currency":"INR","status":"created"}
                                """.formatted(orderId))));

        MvcResult ordRes = mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "ver-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isCreated())
                .andReturn();
        String attemptId = objectMapper.readTree(ordRes.getResponse().getContentAsString()).path("attemptId").asText();

        String validSig = HmacSignatureVerifier.computeHmacSha256Hex(orderId + "|" + paymentId, KEY_SECRET);

        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", "invalid_sig"))))
                .andExpect(status().isBadRequest());

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"order_WRONG","amount":150000,"currency":"INR","status":"captured","captured":true}
                                """.formatted(paymentId))));
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isBadRequest());

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":100000,"currency":"INR","status":"captured","captured":true}
                                """.formatted(paymentId, orderId))));
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isBadRequest());

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":150000,"currency":"USD","status":"captured","captured":true}
                                """.formatted(paymentId, orderId))));
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isBadRequest());

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"authorized","captured":false,"method":"card"}
                                """.formatted(paymentId, orderId))));
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.latestAttempt.status").value("AUTHORIZED"));

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"captured","captured":true,"method":"card"}
                                """.formatted(paymentId, orderId))));
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.paidPaise").value(150000));

        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "bookingId", hold.getId(),
                                "attemptId", attemptId,
                                "gatewayOrderId", orderId,
                                "gatewayPaymentId", paymentId,
                                "gatewaySignature", validSig))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));

        assertThat(paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(hold.getId())).hasSize(1);
    }

    @Test
    void webhookInbox_signature_tampering_failureRecovery_dedup_andOutOfOrderProtection() throws Exception {
        BookingDetails hold = createHoldFor(customerA, 12);
        String orderId = "order_wh_" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "pay_wh_" + UUID.randomUUID().toString().substring(0, 8);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/orders"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","amount":150000,"currency":"INR","status":"created"}
                                """.formatted(orderId))));

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokA)
                        .header("Idempotency-Key", "wh-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isCreated());

        String capturedBody = """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"captured","captured":true,"method":"upi","email":"pii@secret.test","contact":"+919999999999"}}}}
                """.formatted(paymentId, orderId).trim();
        String sig = HmacSignatureVerifier.computeHmacSha256Hex(capturedBody, WEBHOOK_SECRET);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", "bad_sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedBody))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", sig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedBody + " "))
                .andExpect(status().isUnauthorized());

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(503).withBody("Gateway temporarily down")));

        String eventId = "evt_" + UUID.randomUUID().toString().substring(0, 8);
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", sig)
                        .header("X-Razorpay-Event-Id", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.status").value("FAILED"));

        WebhookEvent storedEvent = webhookEventRepository.findByGatewayNameAndDedupKey("RAZORPAY", "EVT:" + eventId).orElseThrow();
        assertThat(storedEvent.getStatus()).isEqualTo(WebhookEventStatus.FAILED);
        assertThat(storedEvent.getSanitizedPayload()).doesNotContain("pii@secret.test").doesNotContain("+919999999999");

        storedEvent.setNextRetryAt(Instant.now().minusSeconds(5));
        webhookEventRepository.save(storedEvent);

        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"captured","captured":true,"method":"upi"}
                                """.formatted(paymentId, orderId))));

        recoveryScheduler.recoverPendingWork();

        WebhookEvent recovered = webhookEventRepository.findById(storedEvent.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(WebhookEventStatus.PROCESSED);
        BookingDetails confirmedBooking = bookingDetailsRepository.findById(hold.getId()).orElseThrow();
        assertThat(confirmedBooking.getPaymentOutcome()).isEqualTo(BookingPaymentOutcome.CAPTURED);
        assertThat(reservationRepository.findById(hold.getReservation().getId()).orElseThrow().getReservationStatus())
                .isEqualTo(ReservationStatus.CONFIRMED);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", sig)
                        .header("X-Razorpay-Event-Id", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.status").value("DUPLICATE_IGNORED"));

        String staleAuthBody = """
                {"event":"payment.authorized","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"authorized","captured":false}}}}
                """.formatted(paymentId, orderId).trim();
        String staleSig = HmacSignatureVerifier.computeHmacSha256Hex(staleAuthBody, WEBHOOK_SECRET);
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/payments/" + paymentId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"id":"%s","order_id":"%s","amount":150000,"currency":"INR","status":"authorized","captured":false}
                                """.formatted(paymentId, orderId))));

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", staleSig)
                        .header("X-Razorpay-Event-Id", "evt_stale_" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(staleAuthBody))
                .andExpect(status().isOk());

        PaymentAttempt attemptAfter = attemptRepository.findByGatewayNameAndGatewayOrderId("RAZORPAY", orderId).orElseThrow();
        assertThat(attemptAfter.getStatus()).isEqualTo(PaymentAttemptStatus.CAPTURED);
    }

    @Test
    void configurationValidation_failsSafelyWhenIncompleteOrSimulatedInProd() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        PaymentProperties prodProps = new PaymentProperties(prodEnv);
        prodProps.setSimulatedGatewayEnabled(true);
        assertThatThrownBy(prodProps::validateConfiguration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Simulated payment gateway");

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        PaymentProperties incomplete = new PaymentProperties(devEnv);
        incomplete.setGatewayEnabled(true);
        assertThatThrownBy(incomplete::validateConfiguration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("incomplete");
    }

    private BookingDetails createHoldFor(User user, int startHourIst) {
        CreateHoldRequest req = new CreateHoldRequest();
        req.setGroundId(ground.getId());
        req.setStartTime(ZonedDateTime.of(openDay, LocalTime.of(startHourIst, 0), IST).toInstant());
        req.setEndTime(ZonedDateTime.of(openDay, LocalTime.of(startHourIst + 1, 0), IST).toInstant());
        return holdService.createHold(req, user.getId(), UUID.randomUUID().toString());
    }

    private User createUser(String email, String name, Set<RoleType> roles) {
        User u = new User(email, name, "hash");
        u.getGlobalRoles().addAll(roles);
        return userRepository.save(u);
    }
}
