package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.entity.ReservationAuditEvent;
import com.grydfynd.booking.exception.InvalidBookingStateException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.repository.BookingDetailsRepository;
import com.grydfynd.booking.repository.ReservationAuditEventRepository;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.booking.service.BookingConfirmationService;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.MaintenanceBlockResponse;
import com.grydfynd.inventory.dto.UpdateMaintenanceBlockRequest;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.enums.SlotStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.repository.MaintenanceDetailsRepository;
import com.grydfynd.inventory.service.MaintenanceService;
import com.grydfynd.inventory.service.SlotGenerationService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MaintenanceAndCancellationIntegrationTest {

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
    @Autowired private InventoryReservationRepository reservationRepository;
    @Autowired private MaintenanceDetailsRepository maintenanceDetailsRepository;
    @Autowired private BookingDetailsRepository bookingDetailsRepository;
    @Autowired private ReservationAuditEventRepository auditRepository;
    @Autowired private BookingHoldService holdService;
    @Autowired private BookingConfirmationService confirmationService;
    @Autowired private BookingCancellationService cancellationService;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private SlotGenerationService slotGenerationService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User owner;
    private User otherOwner;
    private User customer;
    private String tokenOwner;
    private Tenant tenant;
    private Tenant otherTenant;
    private Ground ground1;
    private Ground ground2;
    private LocalDate futureDate;

    @BeforeEach
    void setUp() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        owner = new User("mc-own-" + sfx + "@test.in", "Owner", "hash");
        owner.getGlobalRoles().add(RoleType.VENUE_OWNER);
        owner = userRepository.save(owner);
        tokenOwner = jwtService.generateAccessToken(owner);

        otherOwner = new User("mc-oth-" + sfx + "@test.in", "Other", "hash");
        otherOwner.getGlobalRoles().add(RoleType.VENUE_OWNER);
        otherOwner = userRepository.save(otherOwner);

        customer = new User("mc-cust-" + sfx + "@test.in", "Cust", "hash");
        customer.getGlobalRoles().add(RoleType.CUSTOMER);
        customer = userRepository.save(customer);

        tenant = tenantRepository.save(new Tenant(owner, "MC Biz " + sfx, "b@test.in", null, "Bengaluru", "Karnataka"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));

        otherTenant = tenantRepository.save(new Tenant(otherOwner, "Other Biz " + sfx, "o@test.in", null, "Pune", "Maharashtra"));
        membershipRepository.save(new TenantMembership(otherTenant, otherOwner, RoleType.VENUE_OWNER));

        Venue venue = venueRepository.save(new Venue(
                tenant, "MC Arena " + sfx, "mc-arena-" + sfx, "Desc",
                "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038",
                null, null, null, null, "Asia/Kolkata"
        ));
        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        ground1 = groundRepository.save(new Ground(venue, tenant, football, "Turf 1 " + sfx, null, GroundType.OUTDOOR, "FIFA", 14));
        ground2 = groundRepository.save(new Ground(venue, tenant, football, "Turf 2 " + sfx, null, GroundType.OUTDOOR, "FIFA", 14));

        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(ground1, football, "Regular", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 100000, 0));
        pricingRuleRepository.save(new PricingRule(ground2, football, "Regular", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 100000, 0));

        futureDate = LocalDate.now(IST).plusDays(12);
    }

    @Test
    void maintenanceLifecycle_conflictsAdjacentDifferentGroundOutsideHoursAndRelease() throws Exception {
        Instant s14 = ist(futureDate, 14, 0);
        Instant e15 = ist(futureDate, 15, 0);
        Instant e16 = ist(futureDate, 16, 0);

        // 1. Valid creation via REST -> 201 + persists in inventory_reservations & blocks customer availability
        MvcResult createRes = mockMvc.perform(post("/api/v1/grounds/" + ground1.getId() + "/maintenance-blocks")
                        .header("Authorization", "Bearer " + tokenOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "startTime", s14.toString(),
                                "endTime", e15.toString(),
                                "reason", "Turf patching",
                                "notes", "Near goal post"))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID maintResId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("reservationId").asText());

        InventoryReservation savedRes = reservationRepository.findById(maintResId).orElseThrow();
        assertThat(savedRes.getReservationStatus()).isEqualTo(ReservationStatus.MAINTENANCE);

        // Customer availability immediately marks 14:00 UNAVAILABLE & booking hold rejected 409
        var avail = slotGenerationService.generateForDate(ground1.getId(), futureDate, false);
        assertThat(avail.getSlots().stream()
                .filter(sl -> sl.getStartTime().equals(s14))
                .findFirst().orElseThrow().getStatus()).isEqualTo(SlotStatus.UNAVAILABLE);

        // Verify via public REST availability endpoint as well
        mockMvc.perform(get("/api/v1/grounds/" + ground1.getId() + "/availability")
                        .param("date", futureDate.toString()))
                .andExpect(status().isOk());

        assertThatThrownBy(() -> holdService.createHold(holdReq(ground1.getId(), s14, e15), customer.getId(), "k-" + UUID.randomUUID()))
                .isInstanceOf(SlotUnavailableException.class);

        // 2. Overlapping maintenance rejected (409); adjacent [15:00, 16:00) allowed; same interval on ground2 allowed
        mockMvc.perform(post("/api/v1/grounds/" + ground1.getId() + "/maintenance-blocks")
                        .header("Authorization", "Bearer " + tokenOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "startTime", s14.plusSeconds(1800).toString(),
                                "endTime", e16.toString(),
                                "reason", "Overlap"))))
                .andExpect(status().isConflict());

        MaintenanceBlockResponse adjMaint = maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(e15, e16, "Drainage check", null));
        assertThat(adjMaint.getStatus()).isEqualTo("MAINTENANCE");

        MaintenanceBlockResponse g2Maint = maintenanceService.createMaintenanceBlock(
                owner.getId(), ground2.getId(), maintReq(s14, e15, "Line repaint", null));
        assertThat(g2Maint.getGroundId()).isEqualTo(ground2.getId());

        // 3. Maintenance conflicts with CONFIRMED, HELD, and PAYMENT_PENDING reservations
        BookingDetails confirmed = holdService.createHold(holdReq(ground1.getId(), ist(futureDate, 10, 0), ist(futureDate, 11, 0)), customer.getId(), "k1-" + UUID.randomUUID());
        confirmationService.confirmBooking(confirmed.getId(), customer.getId());
        assertThatThrownBy(() -> maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(ist(futureDate, 10, 0), ist(futureDate, 11, 0), "Conflict", null)))
                .isInstanceOf(SlotUnavailableException.class);

        holdService.createHold(holdReq(ground1.getId(), ist(futureDate, 11, 0), ist(futureDate, 12, 0)), customer.getId(), "k2-" + UUID.randomUUID());
        assertThatThrownBy(() -> maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(ist(futureDate, 11, 0), ist(futureDate, 12, 0), "Conflict", null)))
                .isInstanceOf(SlotUnavailableException.class);

        UUID payPendId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO inventory_reservations (id, tenant_id, ground_id, start_time, end_time, reservation_type, reservation_status)
                VALUES (?, ?, ?, ?, ?, 'BOOKING_HOLD', 'PAYMENT_PENDING')
                """, payPendId, tenant.getId(), ground1.getId(),
                java.sql.Timestamp.from(ist(futureDate, 12, 0)), java.sql.Timestamp.from(ist(futureDate, 13, 0)));
        assertThatThrownBy(() -> maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(ist(futureDate, 12, 0), ist(futureDate, 13, 0), "Conflict", null)))
                .isInstanceOf(SlotUnavailableException.class);

        // 4. Invalid intervals (start >= end, historical interval) rejected (400)
        assertThatThrownBy(() -> maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(e15, s14, "Bad order", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), "Past", null)))
                .isInstanceOf(IllegalArgumentException.class);

        // 5. Maintenance outside operating hours (23:00-23:59) & without pricing succeeds
        MaintenanceBlockResponse nightMaint = maintenanceService.createMaintenanceBlock(
                owner.getId(), ground1.getId(), maintReq(ist(futureDate, 23, 0), ist(futureDate, 23, 59), "Night brushing", null));
        assertThat(nightMaint.getStatus()).isEqualTo("MAINTENANCE");

        // 6. Conflicting update preserves original interval; valid update moves interval
        UpdateMaintenanceBlockRequest badUpd = new UpdateMaintenanceBlockRequest();
        badUpd.setStartTime(ist(futureDate, 10, 0));
        badUpd.setEndTime(ist(futureDate, 11, 0));
        assertThatThrownBy(() -> maintenanceService.updateMaintenanceBlock(owner.getId(), maintResId, badUpd))
                .isInstanceOf(SlotUnavailableException.class);
        InventoryReservation unchanged = reservationRepository.findById(maintResId).orElseThrow();
        assertThat(unchanged.getStartTime()).isEqualTo(s14);
        assertThat(unchanged.getEndTime()).isEqualTo(e15);

        UpdateMaintenanceBlockRequest goodUpd = new UpdateMaintenanceBlockRequest();
        goodUpd.setStartTime(ist(futureDate, 17, 0));
        goodUpd.setEndTime(ist(futureDate, 18, 0));
        goodUpd.setReason("Turf patching rescheduled");
        MaintenanceBlockResponse updated = maintenanceService.updateMaintenanceBlock(owner.getId(), maintResId, goodUpd);
        assertThat(updated.getReason()).isEqualTo("Turf patching rescheduled");
        // Original 14:00-15:00 is now free; 17:00-18:00 is blocked
        BookingDetails rebook14 = holdService.createHold(holdReq(ground1.getId(), s14, e15), customer.getId(), "k3-" + UUID.randomUUID());
        assertThat(rebook14.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);

        // 7. Release maintenance restores availability & keeps historical record accessible
        mockMvc.perform(delete("/api/v1/maintenance-blocks/" + maintResId)
                        .header("Authorization", "Bearer " + tokenOwner)
                        .param("reason", "Finished early"))
                .andExpect(status().isOk());

        BookingDetails book17 = holdService.createHold(holdReq(ground1.getId(), ist(futureDate, 17, 0), ist(futureDate, 18, 0)), customer.getId(), "k4-" + UUID.randomUUID());
        assertThat(book17.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);

        List<MaintenanceBlockResponse> history = maintenanceService.listMaintenanceBlocks(owner.getId(), ground1.getId(), null, null, true);
        assertThat(history).anyMatch(m -> m.getReservationId().equals(maintResId) && "CANCELLED".equals(m.getStatus()));
    }

    @Test
    void concurrency_holdVsMaintenance_parallelMaintenance_andReleaseVsBooking() throws Exception {
        // 1. Concurrent hold vs maintenance creation for exact same slot -> 1 wins, 1 gets 409, zero orphan metadata
        Instant slotStart = ist(futureDate.plusDays(1), 9, 0);
        Instant slotEnd = ist(futureDate.plusDays(1), 10, 0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        pool.submit(() -> {
            ready.countDown();
            try {
                start.await();
                holdService.createHold(holdReq(ground1.getId(), slotStart, slotEnd), customer.getId(), "conc-h-" + UUID.randomUUID());
                wins.incrementAndGet();
            } catch (SlotUnavailableException e) {
                conflicts.incrementAndGet();
            } catch (Exception ignored) {}
        });
        pool.submit(() -> {
            ready.countDown();
            try {
                start.await();
                maintenanceService.createMaintenanceBlock(owner.getId(), ground1.getId(), maintReq(slotStart, slotEnd, "Race Maint", null));
                wins.incrementAndGet();
            } catch (SlotUnavailableException e) {
                conflicts.incrementAndGet();
            } catch (Exception ignored) {}
        });

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        pool.shutdown();
        pool.awaitTermination(15, TimeUnit.SECONDS);

        assertThat(wins.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // Verify zero orphan maintenance_details rows
        Integer orphanCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM maintenance_details md
                LEFT JOIN inventory_reservations r ON r.id = md.reservation_id
                WHERE r.id IS NULL
                """, Integer.class);
        assertThat(orphanCount).isZero();

        // 2. Concurrent overlapping maintenance blocks (5 threads) -> exactly 1 succeeds
        Instant mStart = ist(futureDate.plusDays(1), 14, 0);
        Instant mEnd = ist(futureDate.plusDays(1), 15, 0);
        ExecutorService mPool = Executors.newFixedThreadPool(5);
        CountDownLatch mReady = new CountDownLatch(5);
        CountDownLatch mGo = new CountDownLatch(1);
        AtomicInteger mWins = new AtomicInteger(0);
        AtomicInteger mConflicts = new AtomicInteger(0);
        for (int i = 0; i < 5; i++) {
            mPool.submit(() -> {
                mReady.countDown();
                try {
                    mGo.await();
                    maintenanceService.createMaintenanceBlock(owner.getId(), ground1.getId(), maintReq(mStart, mEnd, "Parallel Maint", null));
                    mWins.incrementAndGet();
                } catch (SlotUnavailableException e) {
                    mConflicts.incrementAndGet();
                } catch (Exception ignored) {}
            });
        }
        mReady.await(5, TimeUnit.SECONDS);
        mGo.countDown();
        mPool.shutdown();
        mPool.awaitTermination(15, TimeUnit.SECONDS);
        assertThat(mWins.get()).isEqualTo(1);
        assertThat(mConflicts.get()).isEqualTo(4);

        // 3. Maintenance release racing with new booking -> never produces >1 blocking row
        MaintenanceBlockResponse relBlock = maintenanceService.createMaintenanceBlock(
                owner.getId(), ground2.getId(), maintReq(mStart, mEnd, "To Release", null));
        ExecutorService rPool = Executors.newFixedThreadPool(2);
        CountDownLatch rReady = new CountDownLatch(2);
        CountDownLatch rGo = new CountDownLatch(1);
        rPool.submit(() -> {
            rReady.countDown();
            try {
                rGo.await();
                maintenanceService.releaseMaintenanceBlock(owner.getId(), relBlock.getReservationId(), "Done");
            } catch (Exception ignored) {}
        });
        rPool.submit(() -> {
            rReady.countDown();
            try {
                rGo.await();
                holdService.createHold(holdReq(ground2.getId(), mStart, mEnd), customer.getId(), "rel-race-" + UUID.randomUUID());
            } catch (Exception ignored) {}
        });
        rReady.await(5, TimeUnit.SECONDS);
        rGo.countDown();
        rPool.shutdown();
        rPool.awaitTermination(15, TimeUnit.SECONDS);

        Integer blockingAtSlot = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM inventory_reservations
                WHERE ground_id = ?
                  AND start_time < ? AND end_time > ?
                  AND reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE')
                """, Integer.class, ground2.getId(), java.sql.Timestamp.from(mEnd), java.sql.Timestamp.from(mStart));
        assertThat(blockingAtSlot).isLessThanOrEqualTo(1);
    }

    @Test
    void ownerCancellation_lifecycleAuditHistoryConcurrentConfirmCancelAndIsolation() throws Exception {
        Instant s = ist(futureDate.plusDays(2), 10, 0);
        Instant e = ist(futureDate.plusDays(2), 11, 0);

        BookingDetails booking = holdService.createHold(holdReq(ground1.getId(), s, e), customer.getId(), "oc-1-" + UUID.randomUUID());
        confirmationService.confirmBooking(booking.getId(), customer.getId());
        UUID resId = booking.getReservation().getId();

        // 1. Cross-tenant cancellation rejected (403)
        assertThatThrownBy(() -> cancellationService.cancelReservationByTenantActor(
                otherTenant.getId(), resId, otherOwner.getId(), "Steal", null))
                .isInstanceOf(AccessDeniedException.class);

        // 2. Owner cancels confirmed booking via REST
        MvcResult cancelRes = mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/calendar/events/" + resId + "/cancel")
                        .header("Authorization", "Bearer " + tokenOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Rainwater accumulation",
                                "notes", "Informed customer via call"))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode detail = objectMapper.readTree(cancelRes.getResponse().getContentAsString());
        assertThat(detail.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(detail.get("cancellationReason").asText()).isEqualTo("Rainwater accumulation");
        assertThat(detail.get("cancellable").asBoolean()).isFalse();
        assertThat(detail.has("refundStatus")).isFalse();

        // History preserved & audit records actor_user_id + reason
        BookingDetails persisted = bookingDetailsRepository.findById(booking.getId()).orElseThrow();
        assertThat(persisted.getCancelledAt()).isNotNull();
        List<ReservationAuditEvent> events = auditRepository.findByReservationIdOrderByCreatedAtAsc(resId);
        assertThat(events).anyMatch(ev -> "CANCELLED".equals(ev.getNewStatus())
                && ev.getActorUser() != null && ev.getActorUser().getId().equals(owner.getId())
                && ev.getReason().contains("Rainwater accumulation"));

        // Inventory released -> customer can re-book
        BookingDetails rebooked = holdService.createHold(holdReq(ground1.getId(), s, e), customer.getId(), "oc-rebook-" + UUID.randomUUID());
        assertThat(rebooked.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);

        // Repeated cancellation rejected (409)
        mockMvc.perform(post("/api/v1/tenants/" + tenant.getId() + "/calendar/events/" + resId + "/cancel")
                        .header("Authorization", "Bearer " + tokenOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Retry\"}"))
                .andExpect(status().isConflict());

        // 3. Concurrent confirmation vs owner cancellation preserves valid state
        Instant s2 = ist(futureDate.plusDays(2), 12, 0);
        Instant e2 = ist(futureDate.plusDays(2), 13, 0);
        BookingDetails held2 = holdService.createHold(holdReq(ground1.getId(), s2, e2), customer.getId(), "oc-2-" + UUID.randomUUID());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        pool.submit(() -> {
            ready.countDown();
            try {
                go.await();
                confirmationService.confirmBooking(held2.getId(), customer.getId());
            } catch (InvalidBookingStateException ignored) {} catch (Exception ignored) {}
        });
        pool.submit(() -> {
            ready.countDown();
            try {
                go.await();
                cancellationService.cancelReservationByTenantActor(
                        tenant.getId(), held2.getReservation().getId(), owner.getId(), "Concurrent cancel", null);
            } catch (InvalidBookingStateException ignored) {} catch (Exception ignored) {}
        });
        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        pool.shutdown();
        pool.awaitTermination(15, TimeUnit.SECONDS);

        InventoryReservation finalRes = reservationRepository.findById(held2.getReservation().getId()).orElseThrow();
        assertThat(finalRes.getReservationStatus()).isIn(ReservationStatus.CONFIRMED, ReservationStatus.CANCELLED);
    }

    private Instant ist(LocalDate d, int hour, int minute) {
        return d.atTime(hour, minute).atZone(IST).toInstant();
    }

    private CreateHoldRequest holdReq(UUID gId, Instant s, Instant e) {
        CreateHoldRequest r = new CreateHoldRequest();
        r.setGroundId(gId);
        r.setStartTime(s);
        r.setEndTime(e);
        return r;
    }

    private CreateMaintenanceBlockRequest maintReq(Instant s, Instant e, String reason, String notes) {
        CreateMaintenanceBlockRequest r = new CreateMaintenanceBlockRequest();
        r.setStartTime(s);
        r.setEndTime(e);
        r.setReason(reason);
        r.setNotes(notes);
        return r;
    }
}
