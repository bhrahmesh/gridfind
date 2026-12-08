package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingCancellationService;
import com.grydfynd.booking.service.BookingConfirmationService;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.service.MaintenanceService;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CalendarQueryAndSummaryIntegrationTest {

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
    @Autowired private BookingConfirmationService confirmationService;
    @Autowired private BookingCancellationService cancellationService;
    @Autowired private MaintenanceService maintenanceService;

    private User ownerA;
    private User managerA;
    private User staffA;
    private User revokedManagerA;
    private User ownerB;
    private User customer;

    private String tokenOwnerA;
    private String tokenManagerA;
    private String tokenStaffA;
    private String tokenRevokedA;
    private String tokenOwnerB;
    private String tokenCustomer;

    private Tenant tenantA;
    private Tenant tenantB;
    private Venue venueA;
    private Ground groundFootball;
    private Ground groundCricket;
    private Ground groundTenantB;
    private Sport football;
    private Sport cricket;

    private LocalDate baseDate;
    private UUID resConfirmed1;
    private UUID resHeld1;
    private UUID resMaint1;
    private UUID resCancelled1;
    private UUID resOvernight;
    private UUID resMaintOutsideHours;

    @BeforeEach
    void setUp() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);

        ownerA = saveUser("cal-own-a-" + sfx + "@test.in", "Owner A", RoleType.VENUE_OWNER);
        managerA = saveUser("cal-mgr-a-" + sfx + "@test.in", "Manager A", RoleType.VENUE_MANAGER);
        staffA = saveUser("cal-stf-a-" + sfx + "@test.in", "Staff A", RoleType.GROUND_STAFF);
        revokedManagerA = saveUser("cal-rev-a-" + sfx + "@test.in", "Revoked A", RoleType.VENUE_MANAGER);
        ownerB = saveUser("cal-own-b-" + sfx + "@test.in", "Owner B", RoleType.VENUE_OWNER);
        customer = saveUser("cal-cust-" + sfx + "@test.in", "Customer C", RoleType.CUSTOMER);
        customer.setPhone("+919876543210");
        customer = userRepository.save(customer);

        tokenOwnerA = jwtService.generateAccessToken(ownerA);
        tokenManagerA = jwtService.generateAccessToken(managerA);
        tokenStaffA = jwtService.generateAccessToken(staffA);
        tokenRevokedA = jwtService.generateAccessToken(revokedManagerA);
        tokenOwnerB = jwtService.generateAccessToken(ownerB);
        tokenCustomer = jwtService.generateAccessToken(customer);

        tenantA = tenantRepository.save(new Tenant(ownerA, "CalBiz A " + sfx, "a@test.in", null, "Bengaluru", "Karnataka"));
        tenantB = tenantRepository.save(new Tenant(ownerB, "CalBiz B " + sfx, "b@test.in", null, "Mumbai", "Maharashtra"));

        membershipRepository.save(new TenantMembership(tenantA, ownerA, RoleType.VENUE_OWNER));
        membershipRepository.save(new TenantMembership(tenantA, managerA, RoleType.VENUE_MANAGER));
        membershipRepository.save(new TenantMembership(tenantA, staffA, RoleType.GROUND_STAFF));
        TenantMembership revoked = new TenantMembership(tenantA, revokedManagerA, RoleType.VENUE_MANAGER);
        revoked.setMembershipStatus(MembershipStatus.REVOKED);
        membershipRepository.save(revoked);

        membershipRepository.save(new TenantMembership(tenantB, ownerB, RoleType.VENUE_OWNER));

        venueA = venueRepository.save(new Venue(
                tenantA, "Cal Arena A " + sfx, "cal-arena-a-" + sfx, "Desc",
                "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038",
                null, null, null, null, "Asia/Kolkata"
        ));
        Venue venueB = venueRepository.save(new Venue(
                tenantB, "Cal Arena B " + sfx, "cal-arena-b-" + sfx, "Desc",
                "Bandra", null, "Mumbai", "Maharashtra", "400050",
                null, null, null, null, "Asia/Kolkata"
        ));

        football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        cricket = sportRepository.findByCodeIgnoreCase("CRICKET").orElseThrow();

        groundFootball = groundRepository.save(new Ground(venueA, tenantA, football, "Turf Alpha " + sfx, null, GroundType.OUTDOOR, "FIFA Turf", 14));
        groundCricket = groundRepository.save(new Ground(venueA, tenantA, cricket, "Nets Beta " + sfx, null, GroundType.COVERED, "Mat", 10));
        groundTenantB = groundRepository.save(new Ground(venueB, tenantB, football, "Mumbai Turf " + sfx, null, GroundType.OUTDOOR, "Turf", 14));

        // Open Mon-Sat 06:00-22:00, Sunday CLOSED (to verify zero-operating-hours safety!)
        baseDate = LocalDate.now(IST).plusDays(10);
        // Ensure baseDate is a Monday and baseDate+6 is Sunday
        while (baseDate.getDayOfWeek() != DayOfWeek.MONDAY) {
            baseDate = baseDate.plusDays(1);
        }
        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venueA, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }
        operatingHoursRepository.save(new OperatingHours(venueA, null, (short) 7, LocalTime.of(6, 0), LocalTime.of(22, 0), true));

        pricingRuleRepository.save(new PricingRule(groundFootball, football, "Base", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 100000, 0));
        pricingRuleRepository.save(new PricingRule(groundCricket, cricket, "Base", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(22, 0), 80000, 0));

        // 1. Confirmed booking on groundFootball: baseDate 10:00-11:00
        BookingDetails b1 = holdService.createHold(holdReq(groundFootball.getId(), ist(baseDate, 10, 0), ist(baseDate, 11, 0)), customer.getId(), "cal-b1-" + sfx);
        confirmationService.confirmBooking(b1.getId(), customer.getId());
        resConfirmed1 = b1.getReservation().getId();

        // 2. Adjacent HELD booking on groundFootball: baseDate 11:00-12:00
        BookingDetails b2 = holdService.createHold(holdReq(groundFootball.getId(), ist(baseDate, 11, 0), ist(baseDate, 12, 0)), customer.getId(), "cal-b2-" + sfx);
        resHeld1 = b2.getReservation().getId();

        // 3. Maintenance on groundCricket: baseDate 14:00-16:00 (2h inside op hours)
        var m1 = maintenanceService.createMaintenanceBlock(ownerA.getId(), groundCricket.getId(),
                maintReq(ist(baseDate, 14, 0), ist(baseDate, 16, 0), "Net repair", "Fix side netting"));
        resMaint1 = m1.getReservationId();

        // 4. Cancelled booking on groundCricket: baseDate 09:00-10:00
        BookingDetails b3 = holdService.createHold(holdReq(groundCricket.getId(), ist(baseDate, 9, 0), ist(baseDate, 10, 0)), customer.getId(), "cal-b3-" + sfx);
        cancellationService.cancelBooking(b3.getId(), customer.getId(), "Customer cancelled");
        resCancelled1 = b3.getReservation().getId();

        // 5. Overnight maintenance on groundFootball: baseDate 23:00 to baseDate+1 01:00 (spans midnight, outside op hours 06-22!)
        var mNight = maintenanceService.createMaintenanceBlock(ownerA.getId(), groundFootball.getId(),
                maintReq(ist(baseDate, 23, 0), ist(baseDate.plusDays(1), 1, 0), "Overnight floodlight calibration", null));
        resOvernight = mNight.getReservationId();
        resMaintOutsideHours = mNight.getReservationId();

        // 6. Outside-range reservation on baseDate+20
        holdService.createHold(holdReq(groundFootball.getId(), ist(baseDate.plusDays(20), 10, 0), ist(baseDate.plusDays(20), 11, 0)), customer.getId(), "cal-far-" + sfx);
    }

    @Test
    void calendarQueries_rangesBoundariesOvernightFiltersOrderingAndValidation() throws Exception {
        // Range covering baseDate 00:00 -> baseDate+1 00:00 (IST)
        String fromDay1 = ZonedDateTime.of(baseDate, LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        String toDay1 = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();

        MvcResult res = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(res.getResponse().getContentAsString());
        assertThat(body.get("venueTimezone").asText()).isEqualTo("Asia/Kolkata");
        assertThat(body.get("canMutate").asBoolean()).isTrue();
        assertThat(body.get("grounds").size()).isEqualTo(2);

        JsonNode events = body.get("events");
        // Includes b3 (09:00), b1 (10:00), b2 (11:00), m1 (14:00), mNight (23:00-01:00 overlapping end boundary)
        assertThat(events.size()).isEqualTo(5);
        // Verify stable ascending start_time ordering
        assertThat(events.get(0).get("reservationId").asText()).isEqualTo(resCancelled1.toString());
        assertThat(events.get(1).get("reservationId").asText()).isEqualTo(resConfirmed1.toString());
        assertThat(events.get(1).get("startTime").asText()).contains("+05:30");
        assertThat(events.get(2).get("reservationId").asText()).isEqualTo(resHeld1.toString());
        assertThat(events.get(3).get("reservationId").asText()).isEqualTo(resMaint1.toString());
        assertThat(events.get(3).get("pricePaise").isNull()).isTrue();
        assertThat(events.get(4).get("reservationId").asText()).isEqualTo(resOvernight.toString());

        // Collection response must NOT leak customer PII
        assertThat(events.get(1).has("customerPhone")).isFalse();
        assertThat(events.get(1).has("customerEmail")).isFalse();

        // Beginning boundary overlap: querying Day 2 [00:00, 06:00) MUST still include overnight mNight (23:00 Day1 -> 01:00 Day2)!
        String fromDay2 = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        String toDay2Morning = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.of(6, 0), IST).toOffsetDateTime().toString();
        MvcResult day2Res = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay2)
                        .param("to", toDay2Morning))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode day2Events = objectMapper.readTree(day2Res.getResponse().getContentAsString()).get("events");
        assertThat(day2Events.size()).isEqualTo(1);
        assertThat(day2Events.get(0).get("reservationId").asText()).isEqualTo(resOvernight.toString());

        // Adjacent non-overlapping intervals: querying [11:00, 12:00) excludes [10:00, 11:00)
        String from11 = ZonedDateTime.of(baseDate, LocalTime.of(11, 0), IST).toOffsetDateTime().toString();
        String to12 = ZonedDateTime.of(baseDate, LocalTime.of(12, 0), IST).toOffsetDateTime().toString();
        MvcResult adjRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", from11)
                        .param("to", to12))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode adjEvents = objectMapper.readTree(adjRes.getResponse().getContentAsString()).get("events");
        assertThat(adjEvents.size()).isEqualTo(1);
        assertThat(adjEvents.get(0).get("reservationId").asText()).isEqualTo(resHeld1.toString());

        // Ground filter
        MvcResult gFilterRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1)
                        .param("groundIds", groundCricket.getId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(gFilterRes.getResponse().getContentAsString()).get("events").size()).isEqualTo(2);

        // Sport filter (FOOTBALL)
        MvcResult sportRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1)
                        .param("sportIds", football.getId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(sportRes.getResponse().getContentAsString()).get("events").size()).isEqualTo(3);

        // Status filter (CONFIRMED)
        MvcResult statusRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1)
                        .param("statuses", "CONFIRMED"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode statusEvents = objectMapper.readTree(statusRes.getResponse().getContentAsString()).get("events");
        assertThat(statusEvents.size()).isEqualTo(1);
        assertThat(statusEvents.get(0).get("reservationId").asText()).isEqualTo(resConfirmed1.toString());

        // Source filter (MAINTENANCE)
        MvcResult srcRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1)
                        .param("sources", "MAINTENANCE"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(srcRes.getResponse().getContentAsString()).get("events").size()).isEqualTo(2);

        // Invalid range (from >= to) -> 400
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", toDay1)
                        .param("to", fromDay1))
                .andExpect(status().isBadRequest());

        // Excessive range (> 31 days) -> 400
        String to40Days = ZonedDateTime.of(baseDate.plusDays(40), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", to40Days))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tenantAuthorization_rbacRedactionAndCrossTenantRejection() throws Exception {
        String fromDay1 = ZonedDateTime.of(baseDate, LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        String toDay1 = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();

        // 1. Owner A & Manager A succeed
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenManagerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isOk());

        // Owner A sees customer contact info on event detail
        MvcResult ownerDetail = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/events/" + resConfirmed1)
                        .header("Authorization", "Bearer " + tokenOwnerA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode ownerDetailJson = objectMapper.readTree(ownerDetail.getResponse().getContentAsString());
        assertThat(ownerDetailJson.get("customerPhone").asText()).isEqualTo("+919876543210");
        assertThat(ownerDetailJson.get("cancellable").asBoolean()).isTrue();

        // Ground staff can read calendar & detail, but cannot mutate and customer contacts are redacted
        MvcResult staffCal = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenStaffA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(staffCal.getResponse().getContentAsString()).get("canMutate").asBoolean()).isFalse();

        MvcResult staffDetail = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/events/" + resConfirmed1)
                        .header("Authorization", "Bearer " + tokenStaffA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode staffDetailJson = objectMapper.readTree(staffDetail.getResponse().getContentAsString());
        assertThat(staffDetailJson.get("customerPhone").isNull()).isTrue();
        assertThat(staffDetailJson.get("cancellable").asBoolean()).isFalse();

        // 2. Cross-tenant owner B rejected (403)
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerB)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isForbidden());

        // 3. Customer rejected (403)
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenCustomer)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isForbidden());

        // 4. Revoked manager rejected (403)
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenRevokedA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isForbidden());

        // 5. Cross-tenant ground identifier rejected (403)
        mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1)
                        .param("groundIds", groundTenantB.getId().toString()))
                .andExpect(status().isForbidden());

        // 6. Cross-tenant reservation detail rejected (403)
        mockMvc.perform(get("/api/v1/tenants/" + tenantB.getId() + "/calendar/events/" + resConfirmed1)
                        .header("Authorization", "Bearer " + tokenOwnerB))
                .andExpect(status().isForbidden());

        // 7. Ground staff & Customer cannot create maintenance or cancel via owner calendar (403)
        mockMvc.perform(post("/api/v1/grounds/" + groundFootball.getId() + "/maintenance-blocks")
                        .header("Authorization", "Bearer " + tokenStaffA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "startTime", ist(baseDate, 17, 0).toString(),
                                "endTime", ist(baseDate, 18, 0).toString(),
                                "reason", "Unauthorized"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/" + tenantA.getId() + "/calendar/events/" + resConfirmed1 + "/cancel")
                        .header("Authorization", "Bearer " + tokenStaffA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Unauthorized\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void calendarSummary_clippingOperatingHoursIntersectionAndZeroHours() throws Exception {
        // Query baseDate [00:00, 24:00):
        // Operating hours per ground = 06:00-22:00 = 16h = 960 min. Two grounds => 1920 min scheduled.
        // Confirmed: b1 = 60 min inside op hours.
        // Held: b2 = 60 min inside op hours.
        // Maintenance: m1 = 120 min inside op hours; mNight = 23:00-24:00 clipped (60 min total, 0 min inside op hours!)
        // Available = 1920 - (60 + 60 + 120) = 1680 min.
        // Utilization = 60 / 1920 * 100 = 3.125 -> 3.13%
        String fromDay1 = ZonedDateTime.of(baseDate, LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        String toDay1 = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();

        MvcResult sumRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/summary")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromDay1)
                        .param("to", toDay1))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode s = objectMapper.readTree(sumRes.getResponse().getContentAsString());
        assertThat(s.get("groundCount").asInt()).isEqualTo(2);
        assertThat(s.get("confirmedCount").asLong()).isEqualTo(1L);
        assertThat(s.get("heldCount").asLong()).isEqualTo(1L);
        assertThat(s.get("maintenanceCount").asLong()).isEqualTo(2L);
        assertThat(s.get("cancelledCount").asLong()).isEqualTo(1L);
        assertThat(s.get("scheduledOperatingMinutes").asLong()).isEqualTo(1920L);
        assertThat(s.get("confirmedOperatingMinutes").asLong()).isEqualTo(60L);
        assertThat(s.get("heldOperatingMinutes").asLong()).isEqualTo(60L);
        assertThat(s.get("maintenanceOperatingMinutes").asLong()).isEqualTo(120L);
        assertThat(s.get("maintenanceTotalMinutes").asLong()).isEqualTo(180L); // 120m + 60m clipped overnight!
        assertThat(s.get("availableOperatingMinutes").asLong()).isEqualTo(1680L);
        assertThat(s.get("utilizationPercentage").asDouble()).isEqualTo(3.13);

        // Partial range overlap clipping: [23:30 Day1, 00:30 Day2) -> mNight clipped to 60 min (30m + 30m), 0 scheduled op hours
        String fromNight = ZonedDateTime.of(baseDate, LocalTime.of(23, 30), IST).toOffsetDateTime().toString();
        String toNight = ZonedDateTime.of(baseDate.plusDays(1), LocalTime.of(0, 30), IST).toOffsetDateTime().toString();
        MvcResult nightRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/summary")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromNight)
                        .param("to", toNight))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode ns = objectMapper.readTree(nightRes.getResponse().getContentAsString());
        assertThat(ns.get("scheduledOperatingMinutes").asLong()).isEqualTo(0L);
        assertThat(ns.get("maintenanceTotalMinutes").asLong()).isEqualTo(60L);
        assertThat(ns.get("maintenanceOperatingMinutes").asLong()).isEqualTo(0L);
        assertThat(ns.get("utilizationPercentage").asDouble()).isEqualTo(0.0);

        // Closed Sunday (baseDate+6): zero scheduled operating hours safely returns 0.0% utilization
        String fromSun = ZonedDateTime.of(baseDate.plusDays(6), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        String toSun = ZonedDateTime.of(baseDate.plusDays(7), LocalTime.MIDNIGHT, IST).toOffsetDateTime().toString();
        MvcResult sunRes = mockMvc.perform(get("/api/v1/tenants/" + tenantA.getId() + "/calendar/summary")
                        .header("Authorization", "Bearer " + tokenOwnerA)
                        .param("venueId", venueA.getId().toString())
                        .param("from", fromSun)
                        .param("to", toSun))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode sun = objectMapper.readTree(sunRes.getResponse().getContentAsString());
        assertThat(sun.get("scheduledOperatingMinutes").asLong()).isEqualTo(0L);
        assertThat(sun.get("availableOperatingMinutes").asLong()).isEqualTo(0L);
        assertThat(sun.get("utilizationPercentage").asDouble()).isEqualTo(0.0);
    }

    private User saveUser(String email, String name, RoleType role) {
        User u = new User(email, name, "hash");
        u.getGlobalRoles().add(role);
        return userRepository.save(u);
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
