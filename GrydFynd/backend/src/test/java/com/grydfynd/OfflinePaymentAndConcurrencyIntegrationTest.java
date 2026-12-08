package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.booking.exception.IdempotencyConflictException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.service.MaintenanceService;
import com.grydfynd.payment.dto.RecordOfflinePaymentRequest;
import com.grydfynd.payment.enums.PaymentMethod;
import com.grydfynd.payment.repository.PaymentRecordRepository;
import com.grydfynd.payment.service.OfflinePaymentService;
import com.grydfynd.pos.dto.AssistedBookingResponse;
import com.grydfynd.pos.dto.CreateAssistedBookingRequest;
import com.grydfynd.pos.service.AssistedBookingService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OfflinePaymentAndConcurrencyIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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
    @Autowired private AssistedBookingService assistedBookingService;
    @Autowired private OfflinePaymentService offlinePaymentService;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private PaymentRecordRepository paymentRecordRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User owner;
    private User staff1;
    private User staff2;
    private User customer;
    private Tenant tenant;
    private Venue venue;
    private Ground groundA;
    private Ground groundB;
    private LocalDate openDay;
    private String tokOwner;
    private String tokStaff1;

    @BeforeEach
    void setUp() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        owner = createUser("p-own-" + sfx + "@test.in", "POS Owner", Set.of(RoleType.VENUE_OWNER));
        staff1 = createUser("p-s1-" + sfx + "@test.in", "POS Staff 1", Set.of(RoleType.CUSTOMER));
        staff2 = createUser("p-s2-" + sfx + "@test.in", "POS Staff 2", Set.of(RoleType.CUSTOMER));
        customer = createUser("p-cu-" + sfx + "@test.in", "Online Player", Set.of(RoleType.CUSTOMER));

        tenant = tenantRepository.save(new Tenant(owner, "Pay Arena " + sfx, "pay@test.in", null, "Bengaluru", "Karnataka"));
        TenantMembership mOwn = new TenantMembership(tenant, owner, RoleType.VENUE_OWNER);
        mOwn.setCanCollectOfflinePayments(true);
        membershipRepository.save(mOwn);

        TenantMembership mS1 = new TenantMembership(tenant, staff1, RoleType.GROUND_STAFF);
        mS1.setCanCollectOfflinePayments(true);
        membershipRepository.save(mS1);

        TenantMembership mS2 = new TenantMembership(tenant, staff2, RoleType.GROUND_STAFF);
        mS2.setCanCollectOfflinePayments(true);
        membershipRepository.save(mS2);

        venue = venueRepository.save(new Venue(
                tenant, "Pay Venue " + sfx, "pv-" + sfx, "Desc",
                "MG Rd", null, "Bengaluru", "Karnataka", "560001",
                null, null, null, null, "Asia/Kolkata"
        ));
        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        groundA = groundRepository.save(new Ground(venue, tenant, football, "Ground A " + sfx, null, GroundType.OUTDOOR, "Turf", 14));
        groundB = groundRepository.save(new Ground(venue, tenant, football, "Ground B " + sfx, null, GroundType.OUTDOOR, "Turf", 14));

        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(groundA, football, "Regular 1200", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 120000, 0));
        pricingRuleRepository.save(new PricingRule(groundB, football, "Regular 1200", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 120000, 0));

        openDay = LocalDate.now(IST).plusDays(7);
        while (openDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            openDay = openDay.plusDays(1);
        }

        tokOwner = jwtService.generateAccessToken(owner);
        tokStaff1 = jwtService.generateAccessToken(staff1);
    }

    @Test
    void partialAndFullOfflinePayments_idempotency_paidCancellationGuard_andDailySummary() throws Exception {
        // 1. Create booking with partial CASH payment (₹400 out of ₹1,200)
        Instant s1 = ist(openDay, 9, 0);
        Instant e1 = ist(openDay, 10, 0);
        String bookingIdem = "partial-create-" + UUID.randomUUID();

        MvcResult createRes = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaff1)
                        .header("Idempotency-Key", bookingIdem)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", groundA.getId(),
                                "startTime", s1,
                                "endTime", e1,
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Cash Player", "phone", "9876543210"),
                                "initialPayment", Map.of("method", "CASH", "amountPaise", 40000)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.collectedPaise").value(40000))
                .andExpect(jsonPath("$.outstandingPaise").value(80000))
                .andExpect(jsonPath("$.payments[0].verificationType").value("STAFF_RECORDED"))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        UUID bookingId = UUID.fromString(createdJson.get("bookingId").asText());
        UUID reservationId = UUID.fromString(createdJson.get("reservationId").asText());

        // Idempotent replay of booking creation creates zero duplicate payment/booking
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaff1)
                        .header("Idempotency-Key", bookingIdem)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", groundA.getId(),
                                "startTime", s1,
                                "endTime", e1,
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Cash Player", "phone", "9876543210"),
                                "initialPayment", Map.of("method", "CASH", "amountPaise", 40000)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()));

        assertThat(paymentRecordRepository.sumRecordedAmountByBookingId(bookingId)).isEqualTo(40000);

        // 2. Reject zero / negative / excess payment
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/payments")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "neg-pay-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CASH\",\"amountPaise\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/payments")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "over-pay-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"UPI_OFFLINE\",\"amountPaise\":90000}"))
                .andExpect(status().isBadRequest());

        // 3. Subsequent UPI_OFFLINE balance payment (₹800) with idempotency
        String upiKey = "upi-bal-" + UUID.randomUUID();
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/payments")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", upiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"UPI_OFFLINE\",\"amountPaise\":80000,\"externalTransactionRef\":\"UTR-55511\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.collectedPaise").value(120000))
                .andExpect(jsonPath("$.outstandingPaise").value(0));

        // Same key replay returns exact state without over-collecting; mismatched amount -> 422
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/payments")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", upiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"UPI_OFFLINE\",\"amountPaise\":80000,\"externalTransactionRef\":\"UTR-55511\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.collectedPaise").value(120000));

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/payments")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", upiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CASH\",\"amountPaise\":50000}"))
                .andExpect(status().isUnprocessableEntity());

        // 4. M9B unlocks paid-booking cancellation: releases slot -> CANCELLED and creates REQUESTED offline refunds (never fake PROCESSED)
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + bookingId + "/cancel")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Customer asked to cancel\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationStatus").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/bookings/" + bookingId + "/refunds")
                        .header("Authorization", "Bearer " + tokOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].refundStatus").value("REQUESTED"))
                .andExpect(jsonPath("$[0].verificationType").value("STAFF_RECORDED"));

        // 5. Daily summary reflects ₹400 cash & ₹800 UPI received today for owner
        LocalDate todayIst = LocalDate.now(IST);
        mockMvc.perform(get("/api/v1/tenants/" + tenant.getId() + "/pos/summary")
                        .header("Authorization", "Bearer " + tokOwner)
                        .param("venueId", venue.getId().toString())
                        .param("date", todayIst.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialsVisible").value(true))
                .andExpect(jsonPath("$.paymentsReceivedTodayCashPaise").value(40000))
                .andExpect(jsonPath("$.paymentsReceivedTodayUpiOfflinePaise").value(80000))
                .andExpect(jsonPath("$.paymentsReceivedTodayTotalPaise").value(120000));

        // 6. Revoking staff permission to collect payments immediately blocks subsequent collection -> 403
        mockMvc.perform(put("/api/v1/tenants/" + tenant.getId() + "/members/" + staff1.getId() + "/permissions")
                        .header("Authorization", "Bearer " + tokOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"canCollectOfflinePayments\":false}"))
                .andExpect(status().isOk());

        // Create second unpaid booking as owner, then verify staff1 can no longer collect cash on it
        MvcResult secondBook = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwner)
                        .header("Idempotency-Key", "unp-2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", groundA.getId(),
                                "startTime", ist(openDay, 10, 0),
                                "endTime", ist(openDay, 11, 0),
                                "source", "PHONE",
                                "customer", Map.of("name", "Phone Player", "phone", "9876500000")
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String b2Id = objectMapper.readTree(secondBook.getResponse().getContentAsString()).get("bookingId").asText();

        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/pos/bookings/" + b2Id + "/payments")
                        .header("Authorization", "Bearer " + tokStaff1)
                        .header("Idempotency-Key", "revoked-pay-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CASH\",\"amountPaise\":120000}"))
                .andExpect(status().isForbidden());

        // Verify audit trail captured payment event with actor_user_id
        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservation_audit_events WHERE reservation_id = ? AND reason LIKE '%Staff-recorded offline payment%'",
                Integer.class, reservationId);
        assertThat(auditCount).isEqualTo(2);
    }

    @Test
    void twentyConcurrentMixedChannelAcquisitions_singleWinnerZeroOrphans_andConcurrentPayments() throws Exception {
        // 1. 20 concurrent overlapping requests (online hold + walk-in + phone + owner + second staff)
        Instant raceStart = ist(openDay, 14, 0);
        Instant raceEnd = ist(openDay, 15, 0);
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    if (idx % 4 == 0) {
                        CreateHoldRequest hr = new CreateHoldRequest();
                        hr.setGroundId(groundA.getId());
                        hr.setStartTime(raceStart);
                        hr.setEndTime(raceEnd);
                        holdService.createHold(hr, customer.getId(), "race-hold-" + idx + "-" + UUID.randomUUID());
                    } else {
                        User actor = (idx % 3 == 0) ? owner : (idx % 2 == 0 ? staff1 : staff2);
                        BookingSource src = (idx % 3 == 0) ? BookingSource.OWNER_CREATED
                                : (idx % 2 == 0 ? BookingSource.WALK_IN : BookingSource.PHONE);
                        assistedBookingService.createAssistedBooking(
                                tenant.getId(),
                                actor.getId(),
                                buildAssistedReq(groundA.getId(), raceStart, raceEnd, src, true),
                                "race-pos-" + idx + "-" + UUID.randomUUID()
                        );
                    }
                    wins.incrementAndGet();
                } catch (SlotUnavailableException ex) {
                    conflicts.incrementAndGet();
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(threads - 1);

        Integer blockingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_reservations WHERE ground_id = ? AND start_time = ? AND reservation_status IN ('HELD','CONFIRMED','MAINTENANCE','PAYMENT_PENDING')",
                Integer.class, groundA.getId(), java.sql.Timestamp.from(raceStart));
        assertThat(blockingCount).isEqualTo(1);

        // Verify zero orphan booking_details or orphan payment_records exist without valid reservation/booking
        Integer orphanDetails = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking_details bd WHERE bd.tenant_id = ? AND NOT EXISTS (SELECT 1 FROM inventory_reservations r WHERE r.id = bd.reservation_id)",
                Integer.class, tenant.getId());
        Integer orphanPayments = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_records pr WHERE pr.tenant_id = ? AND NOT EXISTS (SELECT 1 FROM booking_details bd WHERE bd.id = pr.booking_id)",
                Integer.class, tenant.getId());
        assertThat(orphanDetails).isEqualTo(0);
        assertThat(orphanPayments).isEqualTo(0);

        // 2. Assisted vs Maintenance & Two Staff concurrent tests + Adjacent + Cross-ground both succeed
        AssistedBookingResponse adj = assistedBookingService.createAssistedBooking(
                tenant.getId(),
                staff1.getId(),
                buildAssistedReq(groundA.getId(), ist(openDay, 15, 0), ist(openDay, 16, 0), BookingSource.WALK_IN, false),
                "adj-slot-" + UUID.randomUUID()
        );
        assertThat(adj.getReservationStatus()).isEqualTo("CONFIRMED");

        AssistedBookingResponse otherGroundSameTime = assistedBookingService.createAssistedBooking(
                tenant.getId(),
                staff2.getId(),
                buildAssistedReq(groundB.getId(), raceStart, raceEnd, BookingSource.WALK_IN, false),
                "other-ground-" + UUID.randomUUID()
        );
        assertThat(otherGroundSameTime.getReservationStatus()).isEqualTo("CONFIRMED");

        // Maintenance on adjacent booking slot rejected cleanly
        CreateMaintenanceBlockRequest maintOverlap = new CreateMaintenanceBlockRequest();
        maintOverlap.setStartTime(ist(openDay, 15, 0));
        maintOverlap.setEndTime(ist(openDay, 16, 0));
        maintOverlap.setReason("Overlap test");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                maintenanceService.createMaintenanceBlock(owner.getId(), groundA.getId(), maintOverlap))
                .isInstanceOf(SlotUnavailableException.class);

        // 3. Concurrent payments for remaining balance on booking (`adj`: ₹1,200 unpaid -> 5 threads each trying ₹700!)
        int payThreads = 5;
        ExecutorService payPool = Executors.newFixedThreadPool(payThreads);
        CountDownLatch payReady = new CountDownLatch(payThreads);
        CountDownLatch payStart = new CountDownLatch(1);
        AtomicInteger payWins = new AtomicInteger();
        AtomicInteger payRejected = new AtomicInteger();

        for (int i = 0; i < payThreads; i++) {
            final int idx = i;
            payPool.submit(() -> {
                payReady.countDown();
                try {
                    payStart.await();
                    RecordOfflinePaymentRequest pr = new RecordOfflinePaymentRequest();
                    pr.setMethod(PaymentMethod.CASH);
                    pr.setAmountPaise(70000);
                    offlinePaymentService.recordAdditionalPayment(
                            tenant.getId(),
                            adj.getBookingId(),
                            owner.getId(),
                            pr,
                            "conc-pay-" + idx + "-" + UUID.randomUUID()
                    );
                    payWins.incrementAndGet();
                } catch (IllegalArgumentException ex) {
                    payRejected.incrementAndGet();
                } catch (Exception ex) {
                    unexpected.add(ex);
                }
            });
        }

        payReady.await(5, TimeUnit.SECONDS);
        payStart.countDown();
        payPool.shutdown();
        assertThat(payPool.awaitTermination(15, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        // Since ₹700 + ₹700 = ₹1,400 > ₹1,200, strictly 1 of the 5 threads can win!
        assertThat(payWins.get()).isEqualTo(1);
        assertThat(payRejected.get()).isEqualTo(payThreads - 1);
        assertThat(paymentRecordRepository.sumRecordedAmountByBookingId(adj.getBookingId())).isEqualTo(70000);
    }

    private CreateAssistedBookingRequest buildAssistedReq(
            UUID groundId, Instant start, Instant end, BookingSource source, boolean withInitialPay) {
        CreateAssistedBookingRequest req = new CreateAssistedBookingRequest();
        req.setGroundId(groundId);
        req.setStartTime(start);
        req.setEndTime(end);
        req.setSource(source);
        CreateAssistedBookingRequest.CustomerInput ci = new CreateAssistedBookingRequest.CustomerInput();
        ci.setName("Concurrent Player");
        ci.setPhone("9876543210");
        req.setCustomer(ci);
        if (withInitialPay) {
            CreateAssistedBookingRequest.InitialPaymentInput ip = new CreateAssistedBookingRequest.InitialPaymentInput();
            ip.setMethod(PaymentMethod.CASH);
            ip.setAmountPaise(60000);
            req.setInitialPayment(ip);
        }
        return req;
    }

    private Instant ist(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute).atZone(IST).toInstant();
    }

    private User createUser(String email, String name, Set<RoleType> roles) {
        User u = new User(email, name, "hash");
        u.getGlobalRoles().addAll(roles);
        return userRepository.save(u);
    }
}
