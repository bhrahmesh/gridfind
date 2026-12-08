package com.grydfynd;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.PaymentRecordRepository;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OfflineRefundAndCorrectionAuthorizationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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
    @Autowired private BookingHoldService bookingHoldService;
    @Autowired private PaymentRecordRepository paymentRecordRepository;
    @Autowired private RefundRepository refundRepository;

    private User owner, manager, staff, financeManager, platformAdmin, customer, otherCustomer;
    private Tenant tenant;
    private Ground ground;
    private String tokOwner, tokManager, tokStaff, tokFinance, tokAdmin, tokOtherCustomer;
    private LocalDate openDay;

    @BeforeEach
    void setUp() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);

        owner = createUser("auth-owner-" + sfx + "@test.com", "Owner", Set.of(RoleType.VENUE_OWNER));
        manager = createUser("auth-mgr-" + sfx + "@test.com", "Manager", Set.of(RoleType.VENUE_MANAGER));
        staff = createUser("auth-staff-" + sfx + "@test.com", "Staff", Set.of(RoleType.GROUND_STAFF));
        financeManager = createUser("auth-fin-" + sfx + "@test.com", "Finance", Set.of(RoleType.FINANCE_MANAGER));
        platformAdmin = createUser("auth-adm-" + sfx + "@test.com", "Admin", Set.of(RoleType.PLATFORM_ADMIN));
        customer = createUser("auth-cust-" + sfx + "@test.com", "Customer", Set.of(RoleType.CUSTOMER));
        otherCustomer = createUser("auth-other-" + sfx + "@test.com", "Other", Set.of(RoleType.CUSTOMER));

        tenant = tenantRepository.save(new Tenant(owner, "Auth Turf " + sfx, "a@" + sfx + ".com", "9999999999", "Mumbai", "MH"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));
        membershipRepository.save(new TenantMembership(tenant, manager, RoleType.VENUE_MANAGER));
        membershipRepository.save(new TenantMembership(tenant, staff, RoleType.GROUND_STAFF));
        membershipRepository.save(new TenantMembership(tenant, financeManager, RoleType.FINANCE_MANAGER));

        tokOwner = jwtService.generateAccessToken(owner);
        tokManager = jwtService.generateAccessToken(manager);
        tokStaff = jwtService.generateAccessToken(staff);
        tokFinance = jwtService.generateAccessToken(financeManager);
        tokAdmin = jwtService.generateAccessToken(platformAdmin);
        tokOtherCustomer = jwtService.generateAccessToken(otherCustomer);

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        Venue venue = venueRepository.save(new Venue(
                tenant, "Auth Venue " + sfx, "auth-" + sfx, "Desc",
                "Street 1", null, "Mumbai", "Maharashtra", "400001",
                null, null, null, null, "Asia/Kolkata"
        ));
        ground = groundRepository.save(new Ground(venue, tenant, football, "Auth Ground " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 10));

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

    @Test
    void offlineRefunds_paymentCorrections_andStrictRoleAccessControl() throws Exception {
        MvcResult createPos = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "pos-auth-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground.getId(),
                                "startTime", ZonedDateTime.of(openDay, LocalTime.of(10, 0), IST).toInstant(),
                                "endTime", ZonedDateTime.of(openDay, LocalTime.of(11, 0), IST).toInstant(),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Auth Player", "phone", "9876543210"),
                                "initialPayment", Map.of("method", "CASH", "amountPaise", 100000)
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        UUID bookingId = UUID.fromString(objectMapper.readTree(createPos.getResponse().getContentAsString()).path("bookingId").asText());
        PaymentRecord pr = paymentRecordRepository.findAllByBookingIdOrderByCreatedAtAsc(bookingId).get(0);

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/offline")
                        .header("Authorization", "Bearer " + tokStaff)
                        .header("Idempotency-Key", "stf-rf-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + bookingId + "\",\"paymentRecordId\":\"" + pr.getId()
                                + "\",\"amountPaise\":20000,\"method\":\"CASH\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/payments/" + pr.getId() + "/corrections")
                        .header("Authorization", "Bearer " + tokStaff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correctionType\":\"AMOUNT_ADJUSTMENT_DOWN\",\"correctionDeltaPaise\":20000,\"reason\":\"Staff blocked\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/payments/" + pr.getId() + "/corrections")
                        .header("Authorization", "Bearer " + tokManager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correctionType\":\"AMOUNT_ADJUSTMENT_DOWN\",\"correctionDeltaPaise\":20000,\"reason\":\"Manager also blocked for corrections\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/finance/reconciliation/cases")
                        .header("Authorization", "Bearer " + tokOtherCustomer))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/payments/" + pr.getId() + "/corrections")
                        .header("Authorization", "Bearer " + tokFinance)
                        .header("Idempotency-Key", "fin-corr-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correctionType\":\"AMOUNT_ADJUSTMENT_DOWN\",\"correctionDeltaPaise\":30000,\"reason\":\"Double entered ₹300\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correctionDeltaPaise").value(30000));

        assertThat(paymentRecordRepository.sumRecordedAmountByBookingId(bookingId)).isEqualTo(70000);

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/offline")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "over-rf-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + bookingId + "\",\"paymentRecordId\":\"" + pr.getId()
                                + "\",\"amountPaise\":80000,\"method\":\"CASH\",\"notes\":\"Exceeds post-correction balance\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/cancel")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reasonCode\":\"VENUE_REQUESTED\",\"reason\":\"Rain shutdown\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationStatus").value("CANCELLED"));

        Refund pendingOffline = refundRepository.findAllByBookingIdWithDetailsOrderByCreatedAtAsc(bookingId).get(0);
        assertThat(pendingOffline.getAmountPaise()).isEqualTo(70000);
        assertThat(pendingOffline.getRefundStatus()).isEqualTo(RefundStatus.REQUESTED);

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/" + pendingOffline.getId() + "/settle-offline")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"UPI_OFFLINE\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/refunds/" + pendingOffline.getId() + "/settle-offline")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"UPI_OFFLINE\",\"externalTransactionRef\":\"UTR-RFND-991\",\"notes\":\"Paid via venue UPI\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundStatus").value("PROCESSED"))
                .andExpect(jsonPath("$.externalTransactionRef").value("UTR-RFND-991"));

        CreateHoldRequest req = new CreateHoldRequest();
        req.setGroundId(ground.getId());
        req.setStartTime(ZonedDateTime.of(openDay, LocalTime.of(14, 0), IST).toInstant());
        req.setEndTime(ZonedDateTime.of(openDay, LocalTime.of(15, 0), IST).toInstant());
        BookingDetails custBooking = bookingHoldService.createHold(req, customer.getId(), "cust-iso-" + UUID.randomUUID());

        mockMvc.perform(post("/api/v1/bookings/" + custBooking.getId() + "/cancellation-preview")
                        .header("Authorization", "Bearer " + tokOtherCustomer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/bookings/" + custBooking.getId() + "/refunds")
                        .header("Authorization", "Bearer " + tokOtherCustomer))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/finance/reconciliation/metrics")
                        .header("Authorization", "Bearer " + tokAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openCaseCount").exists());
    }

    private User createUser(String email, String name, Set<RoleType> roles) {
        User u = new User(email, name, "hash");
        u.getGlobalRoles().addAll(roles);
        return userRepository.save(u);
    }
}
