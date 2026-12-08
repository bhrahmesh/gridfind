package com.grydfynd;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.exception.IdempotencyConflictException;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.booking.service.BookingConfirmationService;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.booking.service.ReservationExpiryService;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class InventoryAndBookingIntegrationTest {

    @Autowired private BookingHoldService holdService;
    @Autowired private BookingConfirmationService confirmationService;
    @Autowired private BookingCancellationService cancellationService;
    @Autowired private ReservationExpiryService expiryService;
    @Autowired private InventoryReservationRepository reservationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User customer;
    private Tenant tenant;
    private Ground ground;
    private Instant slot1Start;
    private Instant slot1End;
    private Instant slot2Start;
    private Instant slot2End;

    @BeforeEach
    void setUpFixture() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        User ownerEntity = new User("owner-" + sfx + "@test.in", "Owner", "hash");
        ownerEntity.getGlobalRoles().add(RoleType.VENUE_OWNER);
        User owner = userRepository.save(ownerEntity);
        User custEntity = new User("cust-" + sfx + "@test.in", "Customer", "hash");
        custEntity.getGlobalRoles().add(RoleType.CUSTOMER);
        customer = userRepository.save(custEntity);
        tenant = tenantRepository.save(new Tenant(owner, "Biz " + sfx, "b@test.in", null, "Bengaluru", "Karnataka"));

        Venue venue = venueRepository.save(new Venue(
                tenant, "Arena " + sfx, "arena-" + sfx, "Desc",
                "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038",
                null, null, null, null, "Asia/Kolkata"
        ));

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        ground = groundRepository.save(new Ground(venue, tenant, football, "Turf " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 14));

        LocalDate futureDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(5);
        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(23, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(ground, football, "Regular", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(23, 0), 100000, 0));

        ZoneId ist = ZoneId.of("Asia/Kolkata");
        slot1Start = futureDate.atTime(10, 0).atZone(ist).toInstant();
        slot1End   = futureDate.atTime(11, 0).atZone(ist).toInstant();
        slot2Start = futureDate.atTime(11, 0).atZone(ist).toInstant();
        slot2End   = futureDate.atTime(12, 0).atZone(ist).toInstant();
    }

    private CreateHoldRequest holdReq(UUID gId, Instant s, Instant e) {
        CreateHoldRequest r = new CreateHoldRequest();
        r.setGroundId(gId);
        r.setStartTime(s);
        r.setEndTime(e);
        return r;
    }

    @Test
    void holdConfirmCancelIdempotencyAndAdjacentSlots() {
        // 1. Create hold
        CreateHoldRequest req1 = holdReq(ground.getId(), slot1Start, slot1End);
        BookingDetails hold = holdService.createHold(req1, customer.getId(), "idem-1-" + UUID.randomUUID());
        assertThat(hold.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);
        assertThat(hold.getPriceSnapshotPaise()).isEqualTo(100000);

        // 2. Overlapping hold rejected
        CreateHoldRequest overlapReq = holdReq(ground.getId(), slot1Start, slot1End);
        assertThatThrownBy(() -> holdService.createHold(overlapReq, customer.getId(), "idem-2-" + UUID.randomUUID()))
                .isInstanceOf(SlotUnavailableException.class);

        // 3. Adjacent half-open slot [11:00, 12:00) succeeds
        CreateHoldRequest adjReq = holdReq(ground.getId(), slot2Start, slot2End);
        BookingDetails adjHold = holdService.createHold(adjReq, customer.getId(), "idem-adj-" + UUID.randomUUID());
        assertThat(adjHold.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);

        // 4. Idempotent replay returns exact same booking; different payload with same key throws 422
        String replayKey = "idem-replay-" + UUID.randomUUID();
        LocalDate futureDate2 = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(6);
        Instant s3Start = futureDate2.atTime(10, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        Instant s3End   = futureDate2.atTime(11, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        BookingDetails first = holdService.createHold(holdReq(ground.getId(), s3Start, s3End), customer.getId(), replayKey);
        BookingDetails replayed = holdService.createHold(holdReq(ground.getId(), s3Start, s3End), customer.getId(), replayKey);
        assertThat(replayed.getId()).isEqualTo(first.getId());

        assertThatThrownBy(() -> holdService.createHold(
                holdReq(ground.getId(), s3Start.plusSeconds(3600), s3End.plusSeconds(3600)),
                customer.getId(), replayKey))
                .isInstanceOf(IdempotencyConflictException.class);

        // 5. Confirm HELD -> CONFIRMED
        BookingDetails confirmed = confirmationService.confirmBooking(hold.getId(), customer.getId());
        assertThat(confirmed.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        // 6. Cancel CONFIRMED -> CANCELLED and re-book same slot
        BookingDetails cancelled = cancellationService.cancelBooking(hold.getId(), customer.getId(), "Changed plans");
        assertThat(cancelled.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.CANCELLED);

        BookingDetails rebooked = holdService.createHold(req1, customer.getId(), "idem-rebook-" + UUID.randomUUID());
        assertThat(rebooked.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);
    }

    @Test
    void holdExpiryReleasesSlot() {
        CreateHoldRequest req = holdReq(ground.getId(), slot1Start, slot1End);
        BookingDetails hold = holdService.createHold(req, customer.getId(), "idem-exp-" + UUID.randomUUID());

        // Force expires_at into the past directly in PostgreSQL
        jdbcTemplate.update("UPDATE inventory_reservations SET expires_at = now() - interval '1 minute' WHERE id = ?",
                hold.getReservation().getId());

        int expiredCount = expiryService.expireStaleHolds();
        assertThat(expiredCount).isGreaterThanOrEqualTo(1);

        InventoryReservation updated = reservationRepository.findById(hold.getReservation().getId()).orElseThrow();
        assertThat(updated.getReservationStatus()).isEqualTo(ReservationStatus.EXPIRED);

        // Slot is now free again
        BookingDetails rebooked = holdService.createHold(req, customer.getId(), "idem-after-exp-" + UUID.randomUUID());
        assertThat(rebooked.getReservation().getReservationStatus()).isEqualTo(ReservationStatus.HELD);
    }

    @Test
    void concurrentBookingAttempts_onlyOneSucceeds() throws InterruptedException {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    holdService.createHold(
                            holdReq(ground.getId(), slot1Start, slot1End),
                            customer.getId(),
                            "race-" + idx + "-" + UUID.randomUUID()
                    );
                    successes.incrementAndGet();
                } catch (SlotUnavailableException e) {
                    conflicts.incrementAndGet();
                } catch (Exception e) {
                    // unexpected
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await(10, TimeUnit.SECONDS);
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(threads - 1);
    }

    @Test
    void databaseGistConstraintRejectsOverlapsAcrossAllBlockingStates() {
        List<String> blockingStates = List.of("HELD", "PAYMENT_PENDING", "CONFIRMED", "MAINTENANCE");

        for (int i = 0; i < blockingStates.size(); i++) {
            String state = blockingStates.get(i);
            Instant s = slot1Start.plusSeconds(i * 7200L);
            Instant e = s.plusSeconds(3600L);

            UUID firstId = UUID.randomUUID();
            jdbcTemplate.update("""
                INSERT INTO inventory_reservations (id, tenant_id, ground_id, start_time, end_time, reservation_type, reservation_status)
                VALUES (?, ?, ?, ?, ?, 'BOOKING_HOLD', ?)
                """, firstId, tenant.getId(), ground.getId(), java.sql.Timestamp.from(s), java.sql.Timestamp.from(e), state);

            // Attempt overlapping insert in another blocking state (e.g., HELD or MAINTENANCE)
            assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO inventory_reservations (id, tenant_id, ground_id, start_time, end_time, reservation_type, reservation_status)
                VALUES (?, ?, ?, ?, ?, 'MAINTENANCE', 'MAINTENANCE')
                """, UUID.randomUUID(), tenant.getId(), ground.getId(), java.sql.Timestamp.from(s.plusSeconds(1800)), java.sql.Timestamp.from(e.plusSeconds(1800))))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }
}
