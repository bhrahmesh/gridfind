package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndTenantIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${grydfynd.security.jwt.secret:default-secret-key-must-be-at-least-256-bits-long-for-hmac-sha-256-safety!}")
    private String jwtSecret;

    @Test
    void validAuth_invalidAndExpiredTokenRejection_andCrossTenantIsolation() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String ownerAEmail = "owner-a-" + suffix + "@test.grydfynd.in";
        String ownerBEmail = "owner-b-" + suffix + "@test.grydfynd.in";
        String customerEmail = "cust-" + suffix + "@test.grydfynd.in";

        // 1. Register & login Owner A, Owner B, Customer
        String tokenA = registerAndLogin("Owner A", ownerAEmail, "Pass@1234");
        String tokenB = registerAndLogin("Owner B", ownerBEmail, "Pass@1234");
        String tokenCust = registerAndLogin("Customer C", customerEmail, "Pass@1234");

        // 2. Unauthenticated & invalid & expired token rejections
        mockMvc.perform(get("/api/v1/bookings/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/bookings/me")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        String expiredToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .issuer("grydfynd")
                .issuedAt(Date.from(Instant.now().minusSeconds(3600)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();

        mockMvc.perform(get("/api/v1/bookings/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        // 3. Owner A creates Tenant A and Venue A
        MvcResult tenantRes = mockMvc.perform(post("/api/v1/tenants")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "businessName", "Arena A " + suffix,
                                "city", "Bengaluru",
                                "state", "Karnataka"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String tenantAId = objectMapper.readTree(tenantRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult venueRes = mockMvc.perform(post("/api/v1/tenants/" + tenantAId + "/venues")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Venue A " + suffix,
                                "addressLine1", "100 Feet Road",
                                "city", "Bengaluru",
                                "state", "Karnataka",
                                "postalCode", "560038"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String venueAId = objectMapper.readTree(venueRes.getResponse().getContentAsString()).get("id").asText();
        assertThat(venueAId).isNotBlank();

        // 4. Owner A can read Venue A
        mockMvc.perform(get("/api/v1/venues/" + venueAId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());

        // 5. Cross-tenant access prevention: Owner B & Customer cannot read or mutate Tenant A's venue
        mockMvc.perform(get("/api/v1/venues/" + venueAId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/tenants/" + tenantAId + "/venues")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tenants/" + tenantAId + "/venues")
                        .header("Authorization", "Bearer " + tokenCust)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Unauthorized Venue",
                                "addressLine1", "Road",
                                "city", "Bengaluru",
                                "state", "Karnataka",
                                "postalCode", "560001"
                        ))))
                .andExpect(status().isForbidden());
    }

    private String registerAndLogin(String fullName, String email, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", fullName,
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isCreated());

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
