package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.venue.dto.CreateVenueRequest;
import com.grydfynd.venue.dto.UpdateVenueRequest;
import com.grydfynd.venue.dto.VenueResponse;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundStatus;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.enums.VenueStatus;
import com.grydfynd.venue.repository.*;
import com.grydfynd.venue.service.VenueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DiscoveryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private AmenityRepository amenityRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private VenueService venueService;
    @Autowired private BookingHoldService holdService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String sfx;
    private UUID venueBlr1Id;
    private UUID venueBlr2Id;
    private UUID venueUnpublishedId;
    private UUID groundBlr1Id;
    private Amenity parking;
    private Amenity floodlights;
    private LocalDate testDate;

    @BeforeEach
    void setUp() {
        sfx = UUID.randomUUID().toString().substring(0, 8);
        User ownerEntity = new User("disc-own-" + sfx + "@test.in", "Owner", "hash");
        ownerEntity.getGlobalRoles().add(RoleType.PLATFORM_ADMIN);
        User owner = userRepository.save(ownerEntity);
        User custEntity = new User("disc-cust-" + sfx + "@test.in", "Cust", "hash");
        custEntity.getGlobalRoles().add(RoleType.CUSTOMER);
        User cust = userRepository.save(custEntity);
        Tenant tenant = tenantRepository.save(new Tenant(owner, "DiscBiz " + sfx, "db@test.in", null, "Bengaluru", "Karnataka"));

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        Sport cricket = sportRepository.findByCodeIgnoreCase("CRICKET").orElseThrow();
        parking = amenityRepository.findAll().stream().filter(a -> a.getCode().equals("PARKING")).findFirst().orElseThrow();
        floodlights = amenityRepository.findAll().stream().filter(a -> a.getCode().equals("FLOODLIGHTS")).findFirst().orElseThrow();

        // Venue 1: Bengaluru (Indiranagar 12.9784, 77.6408), Football, ₹800/hr, Parking + Floodlights, Published
        CreateVenueRequest v1Req = new CreateVenueRequest();
        v1Req.setName("Indiranagar Kickoff " + sfx);
        v1Req.setAddressLine1("100 Ft Rd");
        v1Req.setCity("Bengaluru");
        v1Req.setState("Karnataka");
        v1Req.setPostalCode("560038");
        v1Req.setLatitude(new BigDecimal("12.9784000"));
        v1Req.setLongitude(new BigDecimal("77.6408000"));
        v1Req.setAmenityIds(List.of(parking.getId(), floodlights.getId()));
        VenueResponse v1Resp = venueService.createVenue(owner.getId(), tenant.getId(), v1Req);
        venueService.setPublished(owner.getId(), v1Resp.getId(), true);
        venueBlr1Id = v1Resp.getId();

        Venue v1 = venueRepository.findById(venueBlr1Id).orElseThrow();
        Ground g1 = groundRepository.save(new Ground(v1, tenant, football, "Court 1 " + sfx, null, GroundType.OUTDOOR, "Turf", 14));
        groundBlr1Id = g1.getId();
        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(v1, null, dow, LocalTime.of(6, 0), LocalTime.of(23, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(g1, football, "Base", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(23, 0), 80000, 0));

        // Venue 2: Bengaluru (Whitefield 12.9698, 77.7500 — ~12km from Indiranagar), Cricket, ₹1500/hr, Parking only, Published
        CreateVenueRequest v2Req = new CreateVenueRequest();
        v2Req.setName("Whitefield Nets " + sfx);
        v2Req.setAddressLine1("ITPL Main Rd");
        v2Req.setCity("Bengaluru");
        v2Req.setState("Karnataka");
        v2Req.setPostalCode("560066");
        v2Req.setLatitude(new BigDecimal("12.9698000"));
        v2Req.setLongitude(new BigDecimal("77.7500000"));
        v2Req.setAmenityIds(List.of(parking.getId()));
        VenueResponse v2Resp = venueService.createVenue(owner.getId(), tenant.getId(), v2Req);
        venueService.setPublished(owner.getId(), v2Resp.getId(), true);
        venueBlr2Id = v2Resp.getId();

        Venue v2 = venueRepository.findById(venueBlr2Id).orElseThrow();
        Ground g2 = groundRepository.save(new Ground(v2, tenant, cricket, "Net 1 " + sfx, null, GroundType.COVERED, "Mat", 10));
        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(v2, null, dow, LocalTime.of(6, 0), LocalTime.of(23, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(g2, cricket, "Peak", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(23, 0), 150000, 0));

        // Venue 3: Unpublished venue (must NEVER appear)
        CreateVenueRequest v3Req = new CreateVenueRequest();
        v3Req.setName("Private Hidden " + sfx);
        v3Req.setAddressLine1("Secret");
        v3Req.setCity("Bengaluru");
        v3Req.setState("Karnataka");
        v3Req.setPostalCode("560001");
        VenueResponse v3Resp = venueService.createVenue(owner.getId(), tenant.getId(), v3Req);
        venueUnpublishedId = v3Resp.getId();
        Venue v3 = venueRepository.findById(venueUnpublishedId).orElseThrow();
        groundRepository.save(new Ground(v3, tenant, football, "Secret Turf", null, GroundType.OUTDOOR, "Turf", 10));

        // Book 10:00-11:00 on Venue 1 for availability-aware exclusion test
        testDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(7);
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        CreateHoldRequest holdReq = new CreateHoldRequest();
        holdReq.setGroundId(groundBlr1Id);
        holdReq.setStartTime(testDate.atTime(10, 0).atZone(ist).toInstant());
        holdReq.setEndTime(testDate.atTime(11, 0).atZone(ist).toInstant());
        holdService.createHold(holdReq, cust.getId(), "disc-hold-" + sfx);

        // Update Venue 2 coordinates via updateVenue to verify syncLocation on update
        UpdateVenueRequest upd = new UpdateVenueRequest();
        upd.setLatitude(new BigDecimal("12.9698000"));
        upd.setLongitude(new BigDecimal("77.7500000"));
        venueService.updateVenue(owner.getId(), venueBlr2Id, upd);
    }

    @Test
    void searchFiltersGeospatialAvailabilityAndPagination() throws Exception {
        // 1. Search by name (excludes unpublished)
        JsonNode byName = getJson("/api/v1/discovery/venues?q=" + sfx);
        assertThat(byName.get("totalElements").asLong()).isEqualTo(2);
        List<String> ids = byName.get("venues").findValuesAsText("venueId");
        assertThat(ids).containsExactlyInAnyOrder(venueBlr1Id.toString(), venueBlr2Id.toString());
        assertThat(ids).doesNotContain(venueUnpublishedId.toString());

        // 2. Sport filter
        JsonNode bySport = getJson("/api/v1/discovery/venues?q=" + sfx + "&sport=Football");
        assertThat(bySport.get("totalElements").asLong()).isEqualTo(1);
        assertThat(bySport.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr1Id.toString());

        // 3. Price filter
        JsonNode byPrice = getJson("/api/v1/discovery/venues?q=" + sfx + "&maxPricePaise=100000");
        assertThat(byPrice.get("totalElements").asLong()).isEqualTo(1);
        assertThat(byPrice.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr1Id.toString());

        // 4. Multiple amenity AND filter (both Parking + Floodlights -> only Venue 1)
        JsonNode byAmenities = getJson("/api/v1/discovery/venues?q=" + sfx
                + "&amenityIds=" + parking.getId()
                + "&amenityIds=" + floodlights.getId());
        assertThat(byAmenities.get("totalElements").asLong()).isEqualTo(1);
        assertThat(byAmenities.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr1Id.toString());

        // 5. PostGIS radius + DISTANCE_ASC ordering from Indiranagar
        JsonNode nearby5km = getJson("/api/v1/discovery/venues?q=" + sfx
                + "&latitude=12.9784&longitude=77.6408&radiusKm=5&sort=DISTANCE_ASC");
        assertThat(nearby5km.get("totalElements").asLong()).isEqualTo(1);
        assertThat(nearby5km.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr1Id.toString());

        JsonNode nearby20km = getJson("/api/v1/discovery/venues?q=" + sfx
                + "&latitude=12.9784&longitude=77.6408&radiusKm=20&sort=DISTANCE_ASC");
        assertThat(nearby20km.get("totalElements").asLong()).isEqualTo(2);
        assertThat(nearby20km.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr1Id.toString());
        assertThat(nearby20km.get("venues").get(1).get("venueId").asText()).isEqualTo(venueBlr2Id.toString());

        // 6. Verify PostGIS location column was synced on DB
        Boolean hasLoc = jdbcTemplate.queryForObject(
                "SELECT location IS NOT NULL FROM venues WHERE id = ?", Boolean.class, venueBlr2Id);
        assertThat(hasLoc).isTrue();

        // 7. Availability-aware search: 10:00-11:00 on testDate -> Venue 1 is HELD, only Venue 2 returned
        JsonNode avail10 = getJson("/api/v1/discovery/venues?q=" + sfx
                + "&date=" + testDate + "&startTime=10:00&endTime=11:00");
        assertThat(avail10.get("searchMode").asText()).isEqualTo("AVAILABILITY_AWARE");
        assertThat(avail10.get("totalElements").asLong()).isEqualTo(1);
        assertThat(avail10.get("venues").get(0).get("venueId").asText()).isEqualTo(venueBlr2Id.toString());

        // Availability-aware search: 11:00-12:00 on testDate -> both Venue 1 & Venue 2 available
        JsonNode avail11 = getJson("/api/v1/discovery/venues?q=" + sfx
                + "&date=" + testDate + "&startTime=11:00&endTime=12:00&size=1&page=1");
        assertThat(avail11.get("totalElements").asLong()).isEqualTo(2);
        assertThat(avail11.get("totalPages").asInt()).isEqualTo(2);
        assertThat(avail11.get("venues").size()).isEqualTo(1);
    }

    @Test
    void invalidQueryParametersReturn400() throws Exception {
        // Partial lat/lng
        mockMvc.perform(get("/api/v1/discovery/venues?latitude=12.97"))
                .andExpect(status().isBadRequest());

        // Out-of-range latitude
        mockMvc.perform(get("/api/v1/discovery/venues?latitude=95.0&longitude=77.6"))
                .andExpect(status().isBadRequest());

        // Invalid UUID in amenityIds
        mockMvc.perform(get("/api/v1/discovery/venues?amenityIds=not-a-uuid"))
                .andExpect(status().isBadRequest());

        // startTime >= endTime
        mockMvc.perform(get("/api/v1/discovery/venues?date=2026-12-10&startTime=12:00&endTime=11:00"))
                .andExpect(status().isBadRequest());

        // minPrice > maxPrice
        mockMvc.perform(get("/api/v1/discovery/venues?minPricePaise=200000&maxPricePaise=100000"))
                .andExpect(status().isBadRequest());
    }

    private JsonNode getJson(String url) throws Exception {
        MvcResult res = mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }
}
