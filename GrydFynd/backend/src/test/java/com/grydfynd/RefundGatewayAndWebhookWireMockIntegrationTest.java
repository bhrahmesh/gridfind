package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.ReconciliationCaseType;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.gateway.HmacSignatureVerifier;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.repository.ReconciliationCaseRepository;
import com.grydfynd.payment.repository.RefundRepository;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.*;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RefundGatewayAndWebhookWireMockIntegrationTest {

    private static final String KEY_ID = "rzp_test_rf_key";
    private static final String KEY_SECRET = "rzp_test_rf_secret_123456";
    private static final String WEBHOOK_SECRET = "rzp_test_rf_wh_secret_123456";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void overrideGatewayProps(DynamicPropertyRegistry registry) {
        registry.add("grydfynd.payment.gateway-enabled", () -> "true");
        registry.add("grydfynd.payment.simulated-gateway-enabled", () -> "false");
        registry.add("grydfynd.payment.production-refund-enabled", () -> "false");
        registry.add("grydfynd.payment.razorpay.base-url", () -> wireMock.baseUrl());
        registry.add("grydfynd.payment.razorpay.key-id", () -> KEY_ID);
        registry.add("grydfynd.payment.razorpay.key-secret", () -> KEY_SECRET);
        registry.add("grydfynd.payment.razorpay.webhook-secret", () -> WEBHOOK_SECRET);
        registry.add("grydfynd.payment.razorpay.connect-timeout-ms", () -> "500");
        registry.add("grydfynd.payment.razorpay.read-timeout-ms", () -> "600");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private BookingHoldService holdService;
    @Autowired private PaymentRecordRepository paymentRecordRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private ReconciliationCaseRepository caseRepository;
    @Autowired private PaymentProperties paymentProperties;

    private User owner;
    private User customer;
    private Tenant tenant;
    private Ground ground;
    private String tokOwner;
    private String tokCustomer;
    private LocalDate openDay;

    @BeforeEach
    void setUp() {
        wireMock.resetAll();
        String sfx = UUID.randomUUID().toString().substring(0, 8);

        owner = createUser("rf-owner-" + sfx + "@test.com", "RF Owner", Set.of(RoleType.VENUE_OWNER));
        customer = createUser("rf-cust-" + sfx + "@test.com", "RF Customer", Set.of(RoleType.CUSTOMER));

        tenant = tenantRepository.save(new Tenant(owner, "RF Turf " + sfx, "rf@" + sfx + ".com", "9999999999", "Bengaluru", "Karnataka"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));

        tokOwner = jwtService.generateAccessToken(owner);
        tokCustomer = jwtService.generateAccessToken(customer);

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        Venue venue = venueRepository.save(new Venue(
                tenant, "RF Venue " + sfx, "rf-" + sfx, "Desc",
                "Street 1", null, "Bengaluru", "Karnataka", "560001",
                null, null, null, null, "Asia/Kolkata"
        ));
        ground = groundRepository.save(new Ground(venue, tenant, football, "RF Ground " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 10));

        openDay = LocalDate.now(IST).plusDays(5);
        while (openDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            openDay = openDay.plusDays(1);
        }
        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }

        pricingRuleRepository.save(new PricingRule(
                ground, football, "Standard 1000", PricingRuleType.REGULAR, null,
                LocalTime.of(6, 0), LocalTime.of(22, 0), 100000, 0
        ));
    }

    private record PaidSetup(BookingDetails booking, PaymentRecord paymentRecord, String gwOrderId, String gwPayId) {}

    private PaidSetup createCapturedGatewayBooking(int hour, String sfx) throws Exception {
        BookingDetails booking = createHoldFor(customer, hour);

        String uid = UUID.randomUUID().toString().substring(0, 6);
        String gwOrderId = "order_rf_" + sfx + "_" + uid;
        String gwPayId = "pay_rf_" + sfx + "_" + uid;

        wireMock.stubFor(WireMock.post(urlEqualTo("/orders"))
                .willReturn(okJson("{\"id\":\"" + gwOrderId + "\",\"amount\":100000,\"currency\":\"INR\",\"status\":\"created\",\"receipt\":\"" + booking.getBookingReference() + "\"}")));
        wireMock.stubFor(WireMock.get(urlEqualTo("/payments/" + gwPayId))
                .willReturn(okJson("{\"id\":\"" + gwPayId + "\",\"order_id\":\"" + gwOrderId + "\",\"amount\":100000,\"currency\":\"INR\",\"status\":\"captured\",\"captured\":true,\"method\":\"upi\"}")));

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tokCustomer)
                        .header("Idempotency-Key", "ord-" + sfx)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + booking.getId() + "\"}"))
                .andExpect(status().isCreated());

        String sig = HmacSignatureVerifier.computeHmacSha256Hex(gwOrderId + "|" + gwPayId, KEY_SECRET);
        mockMvc.perform(post("/api/v1/payments/verify")
                        .header("Authorization", "Bearer " + tokCustomer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + booking.getId() + "\",\"gatewayOrderId\":\"" + gwOrderId
                                + "\",\"gatewayPaymentId\":\"" + gwPayId + "\",\"gatewaySignature\":\"" + sig + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));

        PaymentRecord pr = paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(booking.getId()).get(0);
        return new PaidSetup(booking, pr, gwOrderId, gwPayId);
    }

    @Test
    void paidCancellation_dispatchesRazorpayRefund_releasesSlot_andAllowsRebooking() throws Exception {
        PaidSetup setup = createCapturedGatewayBooking(8, "cxl1");
        String gwRefundId = "rfnd_wm_full_" + UUID.randomUUID().toString().substring(0, 6);

        wireMock.stubFor(WireMock.post(urlEqualTo("/payments/" + setup.gwPayId() + "/refund"))
                .willReturn(okJson("{\"id\":\"" + gwRefundId + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":100000,\"currency\":\"INR\",\"status\":\"processed\",\"created_at\":"
                        + Instant.now().getEpochSecond() + "}")));

        mockMvc.perform(post("/api/v1/bookings/" + setup.booking().getId() + "/cancellation-preview")
                        .header("Authorization", "Bearer " + tokCustomer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expectedRefundPaise").value(100000))
                .andExpect(jsonPath("$.matchedRefundBps").value(10000));

        mockMvc.perform(post("/api/v1/bookings/" + setup.booking().getId() + "/cancel")
                        .header("Authorization", "Bearer " + tokCustomer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Schedule conflict\",\"expectedRefundPaise\":100000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/bookings/" + setup.booking().getId() + "/refunds")
                        .header("Authorization", "Bearer " + tokCustomer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].refundStatus").value("PROCESSED"))
                .andExpect(jsonPath("$[0].gatewayRefundId").value(gwRefundId))
                .andExpect(jsonPath("$[0].verificationType").value("GATEWAY_VERIFIED"));

        BookingDetails rebooked = createHoldFor(customer, 8);
        assertThat(rebooked.getId()).isNotEqualTo(setup.booking().getId());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/payments/" + setup.paymentRecord().getId() + "/corrections")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correctionType\":\"VOID_FULL_ENTRY\",\"correctionDeltaPaise\":10000,\"reason\":\"Should fail\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void gatewayTimeoutDuringRefundDispatch_marksReconciliationRequired_andRecoversWithoutDuplicateRefund() throws Exception {
        PaidSetup setup = createCapturedGatewayBooking(10, "tmo1");
        String gwRefundId = "rfnd_wm_rec_" + UUID.randomUUID().toString().substring(0, 6);

        wireMock.stubFor(WireMock.post(urlEqualTo("/payments/" + setup.gwPayId() + "/refund"))
                .inScenario("RefundTimeout")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withFixedDelay(1200).withStatus(200).withBody("{\"id\":\"late\"}")));

        MvcResult createRes = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/gateway")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "tmo-ref-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + setup.booking().getId() + "\",\"paymentRecordId\":\""
                                + setup.paymentRecord().getId() + "\",\"amountPaise\":40000,\"notes\":\"Partial refund timeout test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundStatus").value("RECONCILIATION_REQUIRED"))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String refundRef = createdJson.path("refundReference").asText();
        UUID refundId = UUID.fromString(createdJson.path("refundId").asText());

        wireMock.stubFor(WireMock.get(urlEqualTo("/payments/" + setup.gwPayId() + "/refunds"))
                .willReturn(okJson("{\"items\":[{\"id\":\"" + gwRefundId + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":40000,\"currency\":\"INR\",\"status\":\"processed\",\"notes\":{\"refund_reference\":\""
                        + refundRef + "\"}}]}")));

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/" + refundId + "/reconcile")
                        .header("Authorization", "Bearer " + tokOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundStatus").value("PROCESSED"))
                .andExpect(jsonPath("$.gatewayRefundId").value(gwRefundId));

        wireMock.verify(1, postRequestedFor(urlEqualTo("/payments/" + setup.gwPayId() + "/refund")));

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/gateway")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "tmo-ref-over")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + setup.booking().getId() + "\",\"paymentRecordId\":\""
                                + setup.paymentRecord().getId() + "\",\"amountPaise\":60001,\"notes\":\"Over refund attempt\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pendingRefundWebhook_nonRegression_forgedSignatureRejection_andRetryAfterFailure() throws Exception {
        PaidSetup setup = createCapturedGatewayBooking(12, "wh1");
        String uidWh = UUID.randomUUID().toString().substring(0, 6);
        String gwRefundIdFail = "rfnd_wm_fail_" + uidWh;
        String gwRefundIdRetry = "rfnd_wm_retry_" + uidWh;

        wireMock.stubFor(WireMock.post(urlEqualTo("/payments/" + setup.gwPayId() + "/refund"))
                .willReturn(okJson("{\"id\":\"" + gwRefundIdFail + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"pending\"}")));

        MvcResult pendingRes = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/gateway")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "wh-pend-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + setup.booking().getId() + "\",\"paymentRecordId\":\""
                                + setup.paymentRecord().getId() + "\",\"amountPaise\":50000,\"notes\":\"Pending test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundStatus").value("PROCESSING"))
                .andReturn();

        UUID failedRefundId = UUID.fromString(objectMapper.readTree(pendingRes.getResponse().getContentAsString()).path("refundId").asText());

        String failedWebhookBody = "{\"event\":\"refund.failed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\""
                + gwRefundIdFail + "\",\"payment_id\":\"" + setup.gwPayId() + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"failed\",\"error_code\":\"BANK_DECLINE\",\"error_description\":\"Beneficiary account closed\"}}}}";
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", "forged_bad_sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failedWebhookBody))
                .andExpect(status().isUnauthorized());

        assertThat(refundRepository.findById(failedRefundId).orElseThrow().getRefundStatus())
                .isEqualTo(RefundStatus.PROCESSING);

        wireMock.stubFor(WireMock.get(urlEqualTo("/refunds/" + gwRefundIdFail))
                .willReturn(okJson("{\"id\":\"" + gwRefundIdFail + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"failed\",\"error_code\":\"BANK_DECLINE\",\"error_description\":\"Beneficiary account closed\"}")));

        String validSig = HmacSignatureVerifier.computeHmacSha256Hex(failedWebhookBody, WEBHOOK_SECRET);
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", validSig)
                        .header("X-Razorpay-Event-Id", "evt_rfnd_fail_" + uidWh)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failedWebhookBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSED"));

        Refund failedRow = refundRepository.findById(failedRefundId).orElseThrow();
        assertThat(failedRow.getRefundStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(failedRow.getFailureCode()).isEqualTo("BANK_DECLINE");

        wireMock.stubFor(WireMock.get(urlEqualTo("/refunds/" + gwRefundIdFail))
                .willReturn(okJson("{\"id\":\"" + gwRefundIdFail + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"pending\"}")));
        String createdBody = "{\"event\":\"refund.created\",\"payload\":{\"refund\":{\"entity\":{\"id\":\""
                + gwRefundIdFail + "\",\"payment_id\":\"" + setup.gwPayId() + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"pending\"}}}}";
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", HmacSignatureVerifier.computeHmacSha256Hex(createdBody, WEBHOOK_SECRET))
                        .header("X-Razorpay-Event-Id", "evt_rfnd_ooo_" + uidWh)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createdBody))
                .andExpect(status().isOk());
        assertThat(refundRepository.findById(failedRefundId).orElseThrow().getRefundStatus())
                .isEqualTo(RefundStatus.FAILED);

        wireMock.stubFor(WireMock.post(urlEqualTo("/payments/" + setup.gwPayId() + "/refund"))
                .willReturn(okJson("{\"id\":\"" + gwRefundIdRetry + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":50000,\"currency\":\"INR\",\"status\":\"processed\"}")));

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/" + failedRefundId + "/retry")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notes\":\"Customer updated UPI handle\",\"dispatchImmediately\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundStatus").value("PROCESSED"))
                .andExpect(jsonPath("$.gatewayRefundId").value(gwRefundIdRetry));

        String unmatchedGwId = "rfnd_unmatched_999";
        wireMock.stubFor(WireMock.get(urlEqualTo("/refunds/" + unmatchedGwId))
                .willReturn(okJson("{\"id\":\"" + unmatchedGwId + "\",\"payment_id\":\"" + setup.gwPayId()
                        + "\",\"amount\":10000,\"currency\":\"INR\",\"status\":\"processed\"}")));
        String unmatchedBody = "{\"event\":\"refund.processed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\""
                + unmatchedGwId + "\",\"payment_id\":\"" + setup.gwPayId() + "\",\"amount\":10000,\"currency\":\"INR\",\"status\":\"processed\"}}}}";
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", HmacSignatureVerifier.computeHmacSha256Hex(unmatchedBody, WEBHOOK_SECRET))
                        .header("X-Razorpay-Event-Id", "evt_rfnd_unmatched_999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unmatchedBody))
                .andExpect(status().isOk());

        assertThat(caseRepository.findAll())
                .anyMatch(c -> c.getCaseType() == ReconciliationCaseType.UNMATCHED_REFUND_EVENT);
        assertThat(paymentProperties.isProductionRefundEnabled()).isFalse();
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
