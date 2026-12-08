package com.grydfynd;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.entity.TenantMembership;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.*;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentDisabledGatewayIntegrationTest {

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

    @Test
    void defaultDisabledGateway_reportsDisabledConfig_andRejectsOrderCreationWith503() throws Exception {
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        User owner = new User("dis-own-" + sfx + "@test.in", "Dis Owner", "hash");
        owner.getGlobalRoles().add(RoleType.VENUE_OWNER);
        owner = userRepository.save(owner);

        User customer = new User("dis-cu-" + sfx + "@test.in", "Dis Player", "hash");
        customer.getGlobalRoles().add(RoleType.CUSTOMER);
        customer = userRepository.save(customer);

        Tenant tenant = tenantRepository.save(new Tenant(owner, "Dis Arena " + sfx, "d@test.in", null, "Mumbai", "Maharashtra"));
        membershipRepository.save(new TenantMembership(tenant, owner, RoleType.VENUE_OWNER));

        Venue venue = venueRepository.save(new Venue(
                tenant, "Dis Turf " + sfx, "dis-" + sfx, "Desc",
                "Road 1", null, "Mumbai", "Maharashtra", "400001",
                null, null, null, null, "Asia/Kolkata"
        ));

        Sport sport = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        Ground ground = groundRepository.save(new Ground(venue, tenant, sport, "Court D " + sfx, null, GroundType.OUTDOOR, "Turf", 8));

        LocalDate openDay = LocalDate.now(IST).plusDays(6);
        while (openDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            openDay = openDay.plusDays(1);
        }
        for (short dow = 1; dow <= 6; dow++) {
            operatingHoursRepository.save(new OperatingHours(venue, null, dow, LocalTime.of(6, 0), LocalTime.of(22, 0), false));
        }

        pricingRuleRepository.save(new PricingRule(
                ground, sport, "Standard 900", PricingRuleType.REGULAR, null,
                LocalTime.of(6, 0), LocalTime.of(22, 0), 90000, 0
        ));

        CreateHoldRequest req = new CreateHoldRequest();
        req.setGroundId(ground.getId());
        req.setStartTime(ZonedDateTime.of(openDay, LocalTime.of(10, 0), IST).toInstant());
        req.setEndTime(ZonedDateTime.of(openDay, LocalTime.of(11, 0), IST).toInstant());
        BookingDetails hold = holdService.createHold(req, customer.getId(), UUID.randomUUID().toString());

        String tok = jwtService.generateAccessToken(customer);

        mockMvc.perform(get("/api/v1/payments/config")
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onlinePaymentAvailable").value(false))
                .andExpect(jsonPath("$.mode").value("DISABLED"))
                .andExpect(jsonPath("$.simulated").value(false));

        mockMvc.perform(post("/api/v1/payments/orders")
                        .header("Authorization", "Bearer " + tok)
                        .header("Idempotency-Key", "disabled-k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("bookingId", hold.getId()))))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(get("/api/v1/payments/bookings/" + hold.getId())
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onlinePaymentAvailable").value(false))
                .andExpect(jsonPath("$.gatewayMode").value("DISABLED"))
                .andExpect(jsonPath("$.bookingStatus").value("HELD"));
    }
}
