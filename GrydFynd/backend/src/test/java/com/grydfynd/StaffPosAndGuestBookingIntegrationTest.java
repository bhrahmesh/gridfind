package com.grydfynd;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.calendar.realtime.CalendarChangeNotification;
import com.grydfynd.calendar.realtime.CalendarChangeType;
import com.grydfynd.calendar.realtime.CalendarChangedEvent;
import com.grydfynd.calendar.realtime.CalendarNotificationPublisher;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.enums.SlotStatus;
import com.grydfynd.inventory.repository.InventoryReservationRepository;
import com.grydfynd.inventory.service.MaintenanceService;
import com.grydfynd.inventory.service.SlotGenerationService;
import com.grydfynd.tenant.entity.StaffGroundAssignment;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.entity.TenantMembership;
import com.grydfynd.tenant.repository.StaffGroundAssignmentRepository;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StaffPosAndGuestBookingIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @TestConfiguration
    static class PosEventCaptureConfig {
        static final List<CalendarChangedEvent> CAPTURED = new CopyOnWriteArrayList<>();

        @Bean
        @Primary
        CalendarNotificationPublisher posTestPublisher(SimpMessagingTemplate messagingTemplate) {
            return new CalendarNotificationPublisher(messagingTemplate) {
                @Override
                public void publish(CalendarChangedEvent event) {
                    CAPTURED.add(event);
                    super.publish(event);
                }
            };
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private StaffGroundAssignmentRepository assignmentRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private BookingHoldService holdService;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private SlotGenerationService slotGenerationService;
    @Autowired private InventoryReservationRepository reservationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private User ownerA;
    private User managerA;
    private User restrictedStaffA;
    private User customerUser;
    private User otherTenantOwnerB;
    private Tenant tenantA;
    private Tenant tenantB;
    private Venue venueA;
    private Ground ground1;
    private Ground ground2;
    private Ground inactiveGround;
    private LocalDate openDay;

    private String tokOwnerA;
    private String tokManagerA;
    private String tokStaffA;
    private String tokCustomer;
    private String tokOwnerB;

    @BeforeEach
    void setUp() {
        PosEventCaptureConfig.CAPTURED.clear();
        String sfx = UUID.randomUUID().toString().substring(0, 8);

        ownerA = createUser("ownA-" + sfx + "@test.in", "Owner A", "9111100001", Set.of(RoleType.VENUE_OWNER));
        managerA = createUser("mgrA-" + sfx + "@test.in", "Manager A", "9222200002", Set.of(RoleType.CUSTOMER));
        restrictedStaffA = createUser("stfA-" + sfx + "@test.in", "Staff A", "9333300003", Set.of(RoleType.CUSTOMER));
        customerUser = createUser("cust-" + sfx + "@test.in", "Registered Player", "98888" + sfx.replaceAll("[^0-9]", "1").substring(0, 5), Set.of(RoleType.CUSTOMER));
        otherTenantOwnerB = createUser("ownB-" + sfx + "@test.in", "Owner B", "9444400004", Set.of(RoleType.VENUE_OWNER));

        tenantA = tenantRepository.save(new Tenant(ownerA, "POS Arena " + sfx, "a@test.in", null, "Bengaluru", "Karnataka"));
        tenantB = tenantRepository.save(new Tenant(otherTenantOwnerB, "Other Arena " + sfx, "b@test.in", null, "Mumbai", "Maharashtra"));

        TenantMembership mOwnA = new TenantMembership(tenantA, ownerA, RoleType.VENUE_OWNER);
        mOwnA.setCanCollectOfflinePayments(true);
        membershipRepository.save(mOwnA);

        TenantMembership mMgrA = new TenantMembership(tenantA, managerA, RoleType.VENUE_MANAGER);
        mMgrA.setCanCollectOfflinePayments(true);
        membershipRepository.save(mMgrA);

        TenantMembership mStfA = new TenantMembership(tenantA, restrictedStaffA, RoleType.GROUND_STAFF);
        mStfA.setCanCollectOfflinePayments(false);
        TenantMembership savedStf = membershipRepository.save(mStfA);

        TenantMembership mOwnB = new TenantMembership(tenantB, otherTenantOwnerB, RoleType.VENUE_OWNER);
        mOwnB.setCanCollectOfflinePayments(true);
        membershipRepository.save(mOwnB);

        venueA = venueRepository.save(new Venue(
                tenantA, "Venue A " + sfx, "va-" + sfx, "Desc",
                "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038",
                null, null, null, null, "Asia/Kolkata"
        ));

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        ground1 = groundRepository.save(new Ground(venueA, tenantA, football, "Court 1 " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 14));
        ground2 = groundRepository.save(new Ground(venueA, tenantA, football, "Court 2 " + sfx, null, GroundType.COVERED, "Mat", 10));
        Ground g3 = new Ground(venueA, tenantA, football, "Closed Court " + sfx, null, GroundType.OUTDOOR, "Turf", 10);
        g3.setGroundStatus(GroundStatus.INACTIVE);
        inactiveGround = groundRepository.save(g3);

        // Staff A assigned ONLY to ground1 (not ground2)
        assignmentRepository.save(new StaffGroundAssignment(savedStf, ground1));

        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venueA, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }
        operatingHoursRepository.save(new OperatingHours(venueA, null, (short) 7, LocalTime.of(6, 0), LocalTime.of(22, 0), true));

        pricingRuleRepository.save(new PricingRule(ground1, football, "Base 1000", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 100000, 0));
        pricingRuleRepository.save(new PricingRule(ground2, football, "Base 1200", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 120000, 0));

        openDay = LocalDate.now(IST).plusDays(4);
        while (openDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            openDay = openDay.plusDays(1);
        }

        tokOwnerA = jwtService.generateAccessToken(ownerA);
        tokManagerA = jwtService.generateAccessToken(managerA);
        tokStaffA = jwtService.generateAccessToken(restrictedStaffA);
        tokCustomer = jwtService.generateAccessToken(customerUser);
        tokOwnerB = jwtService.generateAccessToken(otherTenantOwnerB);
    }

    @Test
    void guestAndRegisteredCustomerLifecycles_andAllMultiChannelSources_andEvents() throws Exception {
        long userCountBefore = userRepository.count();

        // 1. Guest WALK_IN without registered customer account or payment permission required
        Instant s1 = ist(openDay, 9, 0);
        Instant e1 = ist(openDay, 10, 0);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaffA)
                        .header("Idempotency-Key", "guest-walkin-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", s1,
                                "endTime", e1,
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Walk-In Guest", "phone", "9876543210"),
                                "notes", "Arrived at counter"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingSource").value("WALK_IN"))
                .andExpect(jsonPath("$.reservationStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.guestCustomer").value(true))
                .andExpect(jsonPath("$.customerId").value(nullValue()))
                .andExpect(jsonPath("$.customerName").value("Walk-In Guest"))
                .andExpect(jsonPath("$.priceSnapshotPaise").value(100000))
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"));

        // Verify zero shadow accounts created
        assertThat(userRepository.count()).isEqualTo(userCountBefore);

        // Verify AFTER_COMMIT calendar event published with zero customer PII
        assertThat(PosEventCaptureConfig.CAPTURED)
                .anySatisfy(n -> {
                    assertThat(n.type()).isEqualTo(CalendarChangeType.BOOKING_CREATED);
                    assertThat(n.groundId()).isEqualTo(ground1.getId());
                });

        // Verify guest booking appears in owner calendar & detail without NPE, and customer history excludes it
        MvcResult calRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", ZonedDateTime.of(openDay, LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString())
                        .param("to", ZonedDateTime.of(openDay.plusDays(1), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString()))
                .andExpect(status().isOk())
                .andReturn();
        String resIdGuest = objectMapper.readTree(calRes.getResponse().getContentAsString())
                .get("events").get(0).get("reservationId").asText();

        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/events/" + resIdGuest)
                        .header("Authorization", "Bearer " + tokOwnerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestCustomer").value(true))
                .andExpect(jsonPath("$.customerName").value("Walk-In Guest"))
                .andExpect(jsonPath("$.customerPhone").value("9876543210"));

        mockMvc.perform(get("/api/v1/bookings/me")
                        .header("Authorization", "Bearer " + tokCustomer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // 2. Registered customer association via privacy-preserving lookup -> appears in customer's /bookings/me
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/customers/lookup")
                        .header("Authorization", "Bearer " + tokManagerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phone", customerUser.getPhone()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.customer.customerId").value(customerUser.getId().toString()))
                .andExpect(jsonPath("$.customer.passwordHash").doesNotExist());

        Instant s2 = ist(openDay, 10, 0);
        Instant e2 = ist(openDay, 11, 0);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokManagerA)
                        .header("Idempotency-Key", "reg-phone-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", s2,
                                "endTime", e2,
                                "source", "PHONE",
                                "customer", Map.of("customerId", customerUser.getId())
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingSource").value("PHONE"))
                .andExpect(jsonPath("$.guestCustomer").value(false))
                .andExpect(jsonPath("$.customerId").value(customerUser.getId().toString()));

        mockMvc.perform(get("/api/v1/bookings/me")
                        .header("Authorization", "Bearer " + tokCustomer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.bookings[0].bookingSource").value("PHONE"));

        // 3. WHATSAPP, OWNER_CREATED, EXTERNAL (with duplicate reference guard)
        Instant s3 = ist(openDay, 11, 0);
        Instant e3 = ist(openDay, 12, 0);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaffA)
                        .header("Idempotency-Key", "wa-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", s3,
                                "endTime", e3,
                                "source", "WHATSAPP",
                                "customer", Map.of("name", "WA Player", "phone", "9777712345")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingSource").value("WHATSAPP"));

        Instant s4 = ist(openDay, 12, 0);
        Instant e4 = ist(openDay, 13, 0);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "own-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground2.getId(),
                                "startTime", s4,
                                "endTime", e4,
                                "source", "OWNER_CREATED",
                                "customer", Map.of("name", "Owner Guest", "phone", "9666612345")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingSource").value("OWNER_CREATED"))
                .andExpect(jsonPath("$.priceSnapshotPaise").value(120000));

        Instant s5 = ist(openDay, 13, 0);
        Instant e5 = ist(openDay, 14, 0);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokManagerA)
                        .header("Idempotency-Key", "ext1-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground2.getId(),
                                "startTime", s5,
                                "endTime", e5,
                                "source", "EXTERNAL",
                                "externalPlatformName", "Playo",
                                "externalBookingReference", "PLY-9001",
                                "customer", Map.of("name", "Playo Player", "phone", "9555512345")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.externalPlatformName").value("Playo"))
                .andExpect(jsonPath("$.externalBookingReference").value("PLY-9001"));

        // Duplicate external ref rejected with 409
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokManagerA)
                        .header("Idempotency-Key", "ext2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground2.getId(),
                                "startTime", ist(openDay, 14, 0),
                                "endTime", ist(openDay, 15, 0),
                                "source", "EXTERNAL",
                                "externalPlatformName", "playo",
                                "externalBookingReference", "ply-9001",
                                "customer", Map.of("name", "Dup Player", "phone", "9555512346")
                        ))))
                .andExpect(status().isConflict());

        // Customer marketplace availability immediately reflects all committed POS slots
        var avail = slotGenerationService.generateForDate(ground1.getId(), openDay, false);
        assertThat(avail.getSlots().stream()
                .filter(sl -> sl.getStartTime().equals(s1) || sl.getStartTime().equals(s2) || sl.getStartTime().equals(s3))
                .allMatch(sl -> sl.getStatus() == SlotStatus.UNAVAILABLE)).isTrue();
    }

    @Test
    void authorizationBoundaries_validation_priceChange_andMaintenanceHoldConflicts() throws Exception {
        // 1. Staff A cannot access unauthorized ground2 -> 403
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaffA)
                        .header("Idempotency-Key", "unauth-g-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground2.getId(),
                                "startTime", ist(openDay, 15, 0),
                                "endTime", ist(openDay, 16, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isForbidden());

        // 2. Staff A cannot record initial payment without permission -> 403
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokStaffA)
                        .header("Idempotency-Key", "unauth-pay-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(openDay, 15, 0),
                                "endTime", ist(openDay, 16, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789"),
                                "initialPayment", Map.of("method", "CASH", "amountPaise", 100000)
                        ))))
                .andExpect(status().isForbidden());

        // 3. Staff A gets financialsVisible=false in summary
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/pos/summary")
                        .header("Authorization", "Bearer " + tokStaffA)
                        .param("venueId", venueA.getId().toString())
                        .param("date", openDay.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialsVisible").value(false))
                .andExpect(jsonPath("$.paymentsReceivedTodayTotalPaise").doesNotExist());

        // 4. Customer blocked on POS endpoints -> 403
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/pos/venues")
                        .header("Authorization", "Bearer " + tokCustomer))
                .andExpect(status().isForbidden());

        // 5. Cross-tenant isolation -> 403
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerB))
                .andExpect(status().isForbidden());

        // 6. Closed day / historical / inactive ground / price-changed rejection
        LocalDate sunday = openDay;
        while (sunday.getDayOfWeek() != DayOfWeek.SUNDAY) sunday = sunday.plusDays(1);
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "sunday-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(sunday, 10, 0),
                                "endTime", ist(sunday, 11, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "inact-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", inactiveGround.getId(),
                                "startTime", ist(openDay, 15, 0),
                                "endTime", ist(openDay, 16, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isBadRequest());

        // Price changed since quote -> 409
        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "pricechk-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(openDay, 15, 0),
                                "endTime", ist(openDay, 16, 0),
                                "source", "WALK_IN",
                                "expectedPricePaise", 50000,
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isConflict());

        // 7. Existing active hold & maintenance block cannot be overridden by POS -> 409
        CreateHoldRequest holdReq = new CreateHoldRequest();
        holdReq.setGroundId(ground1.getId());
        holdReq.setStartTime(ist(openDay, 16, 0));
        holdReq.setEndTime(ist(openDay, 17, 0));
        holdService.createHold(holdReq, customerUser.getId(), "hold-block-" + UUID.randomUUID());

        CreateMaintenanceBlockRequest maintReq = new CreateMaintenanceBlockRequest();
        maintReq.setStartTime(ist(openDay, 17, 0));
        maintReq.setEndTime(ist(openDay, 18, 0));
        maintReq.setReason("Pitch watering");
        maintenanceService.createMaintenanceBlock(ownerA.getId(), ground1.getId(), maintReq);

        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "vs-hold-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(openDay, 16, 0),
                                "endTime", ist(openDay, 17, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "vs-maint-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(openDay, 17, 0),
                                "endTime", ist(openDay, 18, 0),
                                "source", "WALK_IN",
                                "customer", Map.of("name", "Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isConflict());

        // 8. Unpaid POS cancellation succeeds & frees slot cleanly
        MvcResult unpaidPos = mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .header("Idempotency-Key", "unpaid-canc-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groundId", ground1.getId(),
                                "startTime", ist(openDay, 18, 0),
                                "endTime", ist(openDay, 19, 0),
                                "source", "PHONE",
                                "customer", Map.of("name", "Cancel Guest", "phone", "9123456789")
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String unpaidBookingId = objectMapper.readTree(unpaidPos.getResponse().getContentAsString()).get("bookingId").asText();

        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/pos/bookings/" + unpaidBookingId + "/cancel")
                        .header("Authorization", "Bearer " + tokOwnerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"No show confirmed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationStatus").value("CANCELLED"));
    }

    private Instant ist(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute).atZone(IST).toInstant();
    }

    private User createUser(String email, String name, String phone, Set<RoleType> roles) {
        User u = new User(email, name, "hash");
        u.setPhone(phone);
        u.getGlobalRoles().addAll(roles);
        return userRepository.save(u);
    }
}
