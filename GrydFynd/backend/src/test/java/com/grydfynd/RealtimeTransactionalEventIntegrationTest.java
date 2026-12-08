package com.grydfynd;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.exception.SlotUnavailableException;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.booking.service.BookingConfirmationService;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.calendar.realtime.CalendarChangeNotification;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.calendar.realtime.CalendarNotificationPublisher;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.MaintenanceBlockResponse;
import com.grydfynd.inventory.dto.UpdateMaintenanceBlockRequest;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.service.MaintenanceService;
import com.grydfynd.booking.service.ReservationExpiryService;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class RealtimeTransactionalEventIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @TestConfiguration
    static class NotificationCaptureConfig {
        static final List<CalendarChangeNotification> CAPTURED = new CopyOnWriteArrayList<>();
        static final AtomicBoolean SIMULATE_BROKER_FAILURE = new AtomicBoolean(false);

        @Bean
        @Primary
        CalendarNotificationPublisher capturingPublisher(SimpMessagingTemplate messagingTemplate) {
            return new CalendarNotificationPublisher(messagingTemplate) {
                @Override
                public void publish(CalendarChangedEvent event) {
                    if (SIMULATE_BROKER_FAILURE.get()) {
                        // Simulate SimpMessagingTemplate exception inside publisher without rethrowing
                        CalendarNotificationPublisher failing = new CalendarNotificationPublisher(null) {
                            @Override
                            public void publish(CalendarChangedEvent ev) {
                                super.publish(ev);
                            }
                        };
                        failing.publish(event);
                        return;
                    }
                    CAPTURED.add(CalendarChangeNotification.fromEvent(event));
                    super.publish(event);
                }
            };
        }
    }

    @Autowired private BookingHoldService holdService;
    @Autowired private BookingConfirmationService confirmationService;
    @Autowired private BookingCancellationService cancellationService;
    @Autowired private ReservationExpiryService expiryService;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private InventoryReservationRepository reservationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User owner;
    private User customer;
    private Tenant tenant;
    private Venue venue;
    private Ground ground;
    private LocalDate futureDate;

    @BeforeEach
    void setUp() {
        NotificationCaptureConfig.CAPTURED.clear();
        NotificationCaptureConfig.SIMULATE_BROKER_FAILURE.set(false);

        String sfx = UUID.randomUUID().toString().substring(0, 8);
        owner = new User("tx-own-" + sfx + "@test.in", "Owner", "hash");
        owner.getGlobalRoles().add(RoleType.VENUE_OWNER);
        owner = userRepository.save(owner);

        customer = new User("tx-cust-" + sfx + "@test.in", "Cust", "hash");
        customer.getGlobalRoles().add(RoleType.CUSTOMER);
        customer = userRepository.save(customer);

        tenant = tenantRepository.save(new Tenant(owner, "TX Biz " + sfx, "tx@test.in", null, "Bengaluru", "Karnataka"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));
        venue = venueRepository.save(new Venue(tenant, "TX Arena " + sfx, "tx-ar-" + sfx, "Desc", "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038", null, null, null, null, "Asia/Kolkata"));
        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        ground = groundRepository.save(new Ground(venue, tenant, football, "TX Turf " + sfx, null, GroundType.OUTDOOR, "Turf", 14));
        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(23, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(ground, football, "Base", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(23, 0), 100000, 0));
        futureDate = LocalDate.now(IST).plusDays(15);
    }

    @Test
    void transactionalEvents_committedMutationsRollbackReplayFailureAndExpiry() {
        Instant s10 = ist(futureDate, 10, 0);
        Instant e11 = ist(futureDate, 11, 0);
        Instant s12 = ist(futureDate, 12, 0);
        Instant e13 = ist(futureDate, 13, 0);

        // 1. Hold creation publishes HOLD_CREATED; idempotent replay publishes ZERO duplicates
        String idemKey = "tx-idem-" + UUID.randomUUID();
        BookingDetails hold = holdService.createHold(holdReq(ground.getId(), s10, e11), customer.getId(), idemKey);
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.HOLD_CREATED);

        holdService.createHold(holdReq(ground.getId(), s10, e11), customer.getId(), idemKey);
        assertThat(forVenue(venue.getId())).hasSize(1);

        // 2. Failed overlapping hold does NOT publish any notification
        NotificationCaptureConfig.CAPTURED.clear();
        assertThatThrownBy(() -> holdService.createHold(holdReq(ground.getId(), s10, e11), customer.getId(), "tx-overlap-" + UUID.randomUUID()))
                .isInstanceOf(SlotUnavailableException.class);
        assertThat(forVenue(venue.getId())).isEmpty();

        // 3. Booking confirmation publishes BOOKING_CONFIRMED
        confirmationService.confirmBooking(hold.getId(), customer.getId());
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.BOOKING_CONFIRMED);

        // 4. Booking cancellation publishes BOOKING_CANCELLED (and hold cancel publishes HOLD_CANCELLED)
        NotificationCaptureConfig.CAPTURED.clear();
        cancellationService.cancelReservationByTenantActor(tenant.getId(), hold.getReservation().getId(), owner.getId(), "Rain", null);
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.BOOKING_CANCELLED);

        NotificationCaptureConfig.CAPTURED.clear();
        BookingDetails hold2 = holdService.createHold(holdReq(ground.getId(), s10, e11), customer.getId(), "tx-hc-" + UUID.randomUUID());
        cancellationService.cancelBooking(hold2.getId(), customer.getId(), "Changed mind");
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.HOLD_CREATED, CalendarChangeType.HOLD_CANCELLED);

        // 5. Maintenance create -> update -> failed update (no notif) -> release
        NotificationCaptureConfig.CAPTURED.clear();
        MaintenanceBlockResponse maint = maintenanceService.createMaintenanceBlock(
                owner.getId(), ground.getId(), maintReq(s12, e13, "Turf wash"));
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.MAINTENANCE_CREATED);

        // Conflicting maintenance update (create blocking booking at 15:00 first)
        holdService.createHold(holdReq(ground.getId(), ist(futureDate, 15, 0), ist(futureDate, 16, 0)), customer.getId(), "tx-blk-" + UUID.randomUUID());
        NotificationCaptureConfig.CAPTURED.clear();
        UpdateMaintenanceBlockRequest badUpd = new UpdateMaintenanceBlockRequest();
        badUpd.setStartTime(ist(futureDate, 15, 0));
        badUpd.setEndTime(ist(futureDate, 16, 0));
        assertThatThrownBy(() -> maintenanceService.updateMaintenanceBlock(owner.getId(), maint.getReservationId(), badUpd))
                .isInstanceOf(SlotUnavailableException.class);
        assertThat(forVenue(venue.getId())).isEmpty();

        // Valid update + release
        UpdateMaintenanceBlockRequest goodUpd = new UpdateMaintenanceBlockRequest();
        goodUpd.setStartTime(ist(futureDate, 17, 0));
        goodUpd.setEndTime(ist(futureDate, 18, 0));
        maintenanceService.updateMaintenanceBlock(owner.getId(), maint.getReservationId(), goodUpd);
        maintenanceService.releaseMaintenanceBlock(owner.getId(), maint.getReservationId(), "Completed");
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .containsExactly(CalendarChangeType.MAINTENANCE_UPDATED, CalendarChangeType.MAINTENANCE_RELEASED);

        // 6. Scheduled hold expiration publishes HOLD_EXPIRED
        BookingDetails expHold = holdService.createHold(holdReq(ground.getId(), ist(futureDate, 20, 0), ist(futureDate, 21, 0)), customer.getId(), "tx-exp-" + UUID.randomUUID());
        jdbcTemplate.update("UPDATE inventory_reservations SET expires_at = now() - interval '2 minutes' WHERE id = ?",
                expHold.getReservation().getId());
        NotificationCaptureConfig.CAPTURED.clear();
        int expiredCount = expiryService.expireStaleHolds();
        assertThat(expiredCount).isGreaterThanOrEqualTo(1);
        assertThat(forVenue(venue.getId())).extracting(CalendarChangeNotification::type)
                .contains(CalendarChangeType.HOLD_EXPIRED);

        // 7. Rolled-back transaction NEVER publishes AFTER_COMMIT notifications
        NotificationCaptureConfig.CAPTURED.clear();
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(CalendarChangedEvent.forReservation(
                    CalendarChangeType.HOLD_CREATED, tenant.getId(), venue.getId(), ground.getId(),
                    UUID.randomUUID(), s10, e11));
            status.setRollbackOnly();
        });
        assertThat(forVenue(venue.getId())).isEmpty();

        // 8. Notification broker failure does NOT invalidate committed reservation
        NotificationCaptureConfig.CAPTURED.clear();
        NotificationCaptureConfig.SIMULATE_BROKER_FAILURE.set(true);
        BookingDetails committedDespiteBrokerFail = holdService.createHold(
                holdReq(ground.getId(), ist(futureDate, 21, 0), ist(futureDate, 22, 0)),
                customer.getId(), "tx-brk-" + UUID.randomUUID());
        InventoryReservation persisted = reservationRepository.findById(committedDespiteBrokerFail.getReservation().getId()).orElseThrow();
        assertThat(persisted.getReservationStatus()).isEqualTo(ReservationStatus.HELD);
    }

    private List<CalendarChangeNotification> forVenue(UUID venueId) {
        return NotificationCaptureConfig.CAPTURED.stream()
                .filter(n -> n.venueId().equals(venueId))
                .toList();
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

    private CreateMaintenanceBlockRequest maintReq(Instant s, Instant e, String reason) {
        CreateMaintenanceBlockRequest r = new CreateMaintenanceBlockRequest();
        r.setStartTime(s);
        r.setEndTime(e);
        r.setReason(reason);
        return r;
    }
}
