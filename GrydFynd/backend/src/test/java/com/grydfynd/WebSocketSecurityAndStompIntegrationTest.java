package com.grydfynd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import com.grydfynd.booking.dto.CreateHoldRequest;
import com.grydfynd.booking.service.BookingHoldService;
import com.grydfynd.calendar.realtime.CalendarChangeNotification;
import com.grydfynd.calendar.realtime.CalendarNotificationPublisher;
import com.grydfynd.inventory.dto.CreateMaintenanceBlockRequest;
import com.grydfynd.inventory.dto.MaintenanceBlockResponse;
import com.grydfynd.inventory.dto.UpdateMaintenanceBlockRequest;
import com.grydfynd.inventory.service.MaintenanceService;
import com.grydfynd.security.websocket.WebSocketSessionRegistry;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.entity.TenantMembership;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.tenant.service.TenantService;
import com.grydfynd.venue.entity.*;
import com.grydfynd.venue.enums.GroundType;
import com.grydfynd.venue.enums.PricingRuleType;
import com.grydfynd.venue.repository.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketSecurityAndStompIntegrationTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @LocalServerPort private int port;

    @Value("${grydfynd.security.jwt.secret:default-secret-key-must-be-at-least-256-bits-long-for-hmac-sha-256-safety!}")
    private String jwtSecret;

    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository membershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private VenueRepository venueRepository;
    @Autowired private GroundRepository groundRepository;
    @Autowired private SportRepository sportRepository;
    @Autowired private OperatingHoursRepository operatingHoursRepository;
    @Autowired private PricingRuleRepository pricingRuleRepository;
    @Autowired private BookingHoldService holdService;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private WebSocketSessionRegistry sessionRegistry;
    @Autowired private ObjectMapper objectMapper;

    private User ownerA;
    private User managerA;
    private User staffA;
    private User revokedA;
    private User suspendedUser;
    private User ownerB;
    private User customer;

    private String tokenOwnerA;
    private String tokenManagerA;
    private String tokenStaffA;
    private String tokenRevokedA;
    private String tokenSuspended;
    private String tokenOwnerB;
    private String tokenCustomer;

    private Tenant tenantA;
    private Tenant tenantB;
    private Venue venueA1;
    private Venue venueA2;
    private Venue venueB1;
    private Ground groundA1;
    private LocalDate futureDate;

    @BeforeEach
    void setUp() {
        String sfx = UUID.randomUUID().toString().substring(0, 8);
        ownerA = saveUser("ws-own-a-" + sfx + "@test.in", "Owner A", RoleType.VENUE_OWNER, AccountStatus.ACTIVE);
        managerA = saveUser("ws-mgr-a-" + sfx + "@test.in", "Manager A", RoleType.VENUE_MANAGER, AccountStatus.ACTIVE);
        staffA = saveUser("ws-stf-a-" + sfx + "@test.in", "Staff A", RoleType.GROUND_STAFF, AccountStatus.ACTIVE);
        revokedA = saveUser("ws-rev-a-" + sfx + "@test.in", "Revoked A", RoleType.VENUE_MANAGER, AccountStatus.ACTIVE);
        suspendedUser = saveUser("ws-susp-" + sfx + "@test.in", "Suspended", RoleType.VENUE_OWNER, AccountStatus.SUSPENDED);
        ownerB = saveUser("ws-own-b-" + sfx + "@test.in", "Owner B", RoleType.VENUE_OWNER, AccountStatus.ACTIVE);
        customer = saveUser("ws-cust-" + sfx + "@test.in", "Customer C", RoleType.CUSTOMER, AccountStatus.ACTIVE);
        customer.setPhone("+919900112233");
        customer = userRepository.save(customer);

        tokenOwnerA = jwtService.generateAccessToken(ownerA);
        tokenManagerA = jwtService.generateAccessToken(managerA);
        tokenStaffA = jwtService.generateAccessToken(staffA);
        tokenRevokedA = jwtService.generateAccessToken(revokedA);
        tokenSuspended = jwtService.generateAccessToken(suspendedUser);
        tokenOwnerB = jwtService.generateAccessToken(ownerB);
        tokenCustomer = jwtService.generateAccessToken(customer);

        tenantA = tenantRepository.save(new Tenant(ownerA, "WS Biz A " + sfx, "a@test.in", null, "Bengaluru", "Karnataka"));
        tenantB = tenantRepository.save(new Tenant(ownerB, "WS Biz B " + sfx, "b@test.in", null, "Mumbai", "Maharashtra"));

        membershipRepository.save(new TenantMembership(tenantA, ownerA, RoleType.VENUE_OWNER));
        membershipRepository.save(new TenantMembership(tenantA, managerA, RoleType.VENUE_MANAGER));
        membershipRepository.save(new TenantMembership(tenantA, staffA, RoleType.GROUND_STAFF));
        TenantMembership rev = new TenantMembership(tenantA, revokedA, RoleType.VENUE_MANAGER);
        rev.setMembershipStatus(MembershipStatus.REVOKED);
        membershipRepository.save(rev);

        membershipRepository.save(new TenantMembership(tenantB, ownerB, RoleType.VENUE_OWNER));

        venueA1 = venueRepository.save(new Venue(tenantA, "WS Arena A1 " + sfx, "ws-a1-" + sfx, "Desc", "100 Ft Rd", null, "Bengaluru", "Karnataka", "560038", null, null, null, null, "Asia/Kolkata"));
        venueA2 = venueRepository.save(new Venue(tenantA, "WS Arena A2 " + sfx, "ws-a2-" + sfx, "Desc", "Indiranagar", null, "Bengaluru", "Karnataka", "560038", null, null, null, null, "Asia/Kolkata"));
        venueB1 = venueRepository.save(new Venue(tenantB, "WS Arena B1 " + sfx, "ws-b1-" + sfx, "Desc", "Bandra", null, "Mumbai", "Maharashtra", "400050", null, null, null, null, "Asia/Kolkata"));

        Sport football = sportRepository.findByCodeIgnoreCase("FOOTBALL").orElseThrow();
        groundA1 = groundRepository.save(new Ground(venueA1, tenantA, football, "WS Turf " + sfx, null, GroundType.OUTDOOR, "Turf", 14));
        for (short dow = 1; dow <= 7; dow++) {
            operatingHoursRepository.save(new OperatingHours(venueA1, null, dow, LocalTime.of(6, 0), LocalTime.of(23, 0), false));
        }
        pricingRuleRepository.save(new PricingRule(groundA1, football, "Regular", PricingRuleType.REGULAR, null, LocalTime.of(6, 0), LocalTime.of(23, 0), 100000, 0));

        futureDate = LocalDate.now(IST).plusDays(14);
    }

    @Test
    void connectAuthentication_rejectsMissingInvalidExpiredMalformedSuspendedAndBadOrigin() throws Exception {
        WebSocketStompClient stompClient = createStompClient();

        // 1. Valid access token connects cleanly
        StompSession validSession = connectWithToken(stompClient, tokenOwnerA, "http://localhost:3000");
        assertThat(validSession.isConnected()).isTrue();
        validSession.disconnect();

        // 2. Missing Authorization header rejected
        assertThatThrownBy(() -> connectWithoutAuthHeader(stompClient))
                .isInstanceOf(Exception.class);

        // 3. Invalid signature rejected
        String badSigToken = Jwts.builder()
                .subject(ownerA.getId().toString())
                .issuer("grydfynd")
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor("different-secret-key-at-least-256-bits-long-for-test-only!".getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThatThrownBy(() -> connectWithToken(stompClient, badSigToken, "http://localhost:3000"))
                .isInstanceOf(Exception.class);

        // 4. Expired token rejected
        String expiredToken = Jwts.builder()
                .subject(ownerA.getId().toString())
                .issuer("grydfynd")
                .issuedAt(Date.from(Instant.now().minusSeconds(600)))
                .expiration(Date.from(Instant.now().minusSeconds(30)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThatThrownBy(() -> connectWithToken(stompClient, expiredToken, "http://localhost:3000"))
                .isInstanceOf(Exception.class);

        // 5. Suspended account rejected
        assertThatThrownBy(() -> connectWithToken(stompClient, tokenSuspended, "http://localhost:3000"))
                .isInstanceOf(Exception.class);

        // 6. Malformed header (non-Bearer) rejected
        StompHeaders badHeaders = new StompHeaders();
        badHeaders.add("Authorization", "Token " + tokenOwnerA);
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin("http://localhost:3000");
        assertThatThrownBy(() -> stompClient.connectAsync(wsUrl(), wsHeaders, badHeaders, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS))
                .isInstanceOf(Exception.class);

        // 7. Disallowed Origin rejected during handshake
        assertThatThrownBy(() -> connectWithToken(stompClient, tokenOwnerA, "https://evil.example.com"))
                .isInstanceOf(Exception.class);

        // 8. Short-lived active token expires -> session registry sweep closes open connection
        String shortLivedToken = Jwts.builder()
                .subject(ownerA.getId().toString())
                .issuer("grydfynd")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(2)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        CountDownLatch transportClosed = new CountDownLatch(1);
        StompSession expSession = connectWithTokenAndHandler(stompClient, shortLivedToken, new StompSessionHandlerAdapter() {
            @Override
            public void handleTransportError(StompSession session, Throwable exception) {
                transportClosed.countDown();
            }
        });
        expSession.subscribe(CalendarNotificationPublisher.topicForVenue(tenantA.getId(), venueA1.getId()), new StompFrameHandler() {
            @Override public Type getPayloadType(StompHeaders headers) { return byte[].class; }
            @Override public void handleFrame(StompHeaders headers, Object payload) {}
        });
        // Wait briefly past 2s expiration, then trigger sweep
        AwaitHelper.waitUntil(() -> {
            sessionRegistry.sweepExpiredAndRevokedSessions();
            return !expSession.isConnected() || transportClosed.getCount() == 0;
        }, 5000);
        assertThat(expSession.isConnected()).isFalse();
    }

    @Test
    void subscriptionAuthorization_multiSessionIsolationPiiAbsenceAndRevocation() throws Exception {
        WebSocketStompClient stompClient = createStompClient();
        String topicA1 = CalendarNotificationPublisher.topicForVenue(tenantA.getId(), venueA1.getId());
        String topicA2 = CalendarNotificationPublisher.topicForVenue(tenantA.getId(), venueA2.getId());
        String topicB1 = CalendarNotificationPublisher.topicForVenue(tenantB.getId(), venueB1.getId());

        // 1. Authorized clients: Owner A, Manager A, Ground Staff A subscribe to venue A1;
        //    Owner A also subscribes to venue A2; Owner B subscribes to venue B1.
        BlockingQueue<String> ownerA1Msgs = new LinkedBlockingQueue<>();
        BlockingQueue<String> managerA1Msgs = new LinkedBlockingQueue<>();
        BlockingQueue<String> staffA1Msgs = new LinkedBlockingQueue<>();
        BlockingQueue<String> ownerA2Msgs = new LinkedBlockingQueue<>();
        BlockingQueue<String> ownerB1Msgs = new LinkedBlockingQueue<>();

        CountDownLatch managerDisconnected = new CountDownLatch(1);
        CountDownLatch staffDisconnected = new CountDownLatch(1);

        StompSession ownerSession = connectWithToken(stompClient, tokenOwnerA, "http://localhost:3000");
        StompSession managerSession = connectWithTokenAndHandler(stompClient, tokenManagerA, new StompSessionHandlerAdapter() {
            @Override public void handleTransportError(StompSession s, Throwable ex) { managerDisconnected.countDown(); }
        });
        StompSession staffSession = connectWithTokenAndHandler(stompClient, tokenStaffA, new StompSessionHandlerAdapter() {
            @Override public void handleTransportError(StompSession s, Throwable ex) { staffDisconnected.countDown(); }
        });
        StompSession ownerBSession = connectWithToken(stompClient, tokenOwnerB, "http://localhost:3000");

        subscribeRaw(ownerSession, topicA1, ownerA1Msgs);
        subscribeRaw(ownerSession, topicA2, ownerA2Msgs);
        subscribeRaw(managerSession, topicA1, managerA1Msgs);
        subscribeRaw(staffSession, topicA1, staffA1Msgs);
        subscribeRaw(ownerBSession, topicB1, ownerB1Msgs);

        // 2. Unauthorized subscriptions & fake client SEND rejected:
        assertSubscriptionRejected(stompClient, tokenCustomer, topicA1);
        assertSubscriptionRejected(stompClient, tokenOwnerB, topicA1);
        assertSubscriptionRejected(stompClient, tokenRevokedA, topicA1);
        assertSubscriptionRejected(stompClient, tokenOwnerA, "/topic/tenants/" + tenantA.getId() + "/venues/" + venueB1.getId() + "/calendar");
        assertSubscriptionRejected(stompClient, tokenOwnerA, "/topic/tenants/*/venues/*/calendar");
        assertSubscriptionRejected(stompClient, tokenOwnerA, "/topic/arbitrary");

        // Fake client SEND rejected cleanly
        CountDownLatch sendError = new CountDownLatch(1);
        StompSession senderSession = connectWithTokenAndHandler(stompClient, tokenOwnerA, new StompSessionHandlerAdapter() {
            @Override
            public void handleFrame(StompHeaders headers, Object payload) {}
            @Override
            public void handleException(StompSession session, StompCommand command, StompHeaders headers, byte[] payload, Throwable exception) {
                sendError.countDown();
            }
            @Override
            public void handleTransportError(StompSession session, Throwable exception) {
                sendError.countDown();
            }
        });
        senderSession.send(topicA1, "{\"fake\":true}".getBytes(StandardCharsets.UTF_8));
        assertThat(sendError.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(ownerA1Msgs.poll(200, TimeUnit.MILLISECONDS)).isNull();

        // 3. Create customer hold on groundA1 -> Owner A1, Manager A1, Staff A1 receive notification;
        //    Venue A2 and Tenant B receive NOTHING; notification contains zero customer PII!
        Instant s10 = ist(futureDate, 10, 0);
        Instant e11 = ist(futureDate, 11, 0);
        holdService.createHold(holdReq(groundA1.getId(), s10, e11), customer.getId(), "ws-h1-" + UUID.randomUUID());

        String rawOwnerMsg = ownerA1Msgs.poll(5, TimeUnit.SECONDS);
        String rawMgrMsg = managerA1Msgs.poll(5, TimeUnit.SECONDS);
        String rawStaffMsg = staffA1Msgs.poll(5, TimeUnit.SECONDS);
        assertThat(rawOwnerMsg).isNotNull();
        assertThat(rawMgrMsg).isNotNull();
        assertThat(rawStaffMsg).isNotNull();
        assertThat(ownerA2Msgs.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(ownerB1Msgs.poll(300, TimeUnit.MILLISECONDS)).isNull();

        // Check payload structure and zero PII
        JsonNode json = objectMapper.readTree(rawOwnerMsg);
        assertThat(json.get("type").asText()).isEqualTo("HOLD_CREATED");
        assertThat(json.get("venueId").asText()).isEqualTo(venueA1.getId().toString());
        assertThat(rawOwnerMsg).doesNotContain(customer.getEmail());
        assertThat(rawOwnerMsg).doesNotContain("+919900112233");
        assertThat(rawOwnerMsg).doesNotContain("Customer C");

        // 4. Maintenance update includes BOTH new and previous intervals
        CreateMaintenanceBlockRequest mReq = new CreateMaintenanceBlockRequest();
        mReq.setStartTime(ist(futureDate, 14, 0));
        mReq.setEndTime(ist(futureDate, 15, 0));
        mReq.setReason("Turf brush");
        MaintenanceBlockResponse createdMaint = maintenanceService.createMaintenanceBlock(ownerA.getId(), groundA1.getId(), mReq);
        String maintCreateMsg = ownerA1Msgs.poll(5, TimeUnit.SECONDS);
        assertThat(maintCreateMsg).contains("MAINTENANCE_CREATED");
        managerA1Msgs.poll(5, TimeUnit.SECONDS);
        staffA1Msgs.poll(5, TimeUnit.SECONDS);

        UpdateMaintenanceBlockRequest mUpd = new UpdateMaintenanceBlockRequest();
        mUpd.setStartTime(ist(futureDate, 16, 0));
        mUpd.setEndTime(ist(futureDate, 17, 0));
        maintenanceService.updateMaintenanceBlock(ownerA.getId(), createdMaint.getReservationId(), mUpd);

        String maintUpdMsg = ownerA1Msgs.poll(5, TimeUnit.SECONDS);
        assertThat(maintUpdMsg).isNotNull();
        JsonNode updJson = objectMapper.readTree(maintUpdMsg);
        assertThat(updJson.get("type").asText()).isEqualTo("MAINTENANCE_UPDATED");
        assertThat(Instant.parse(updJson.get("affectedFrom").asText())).isEqualTo(ist(futureDate, 16, 0));
        assertThat(Instant.parse(updJson.get("previousFrom").asText())).isEqualTo(ist(futureDate, 14, 0));
        managerA1Msgs.poll(5, TimeUnit.SECONDS);
        staffA1Msgs.poll(5, TimeUnit.SECONDS);

        // 5. Revoke Manager A while ALREADY connected -> session closed immediately & receives NO further events!
        tenantService.revokeStaff(ownerA.getId(), tenantA.getId(), managerA.getId());
        assertThat(managerDisconnected.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(managerSession.isConnected()).isFalse();

        // 6. Suspend Staff A while ALREADY connected -> session sweep disconnects Staff A
        staffA.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.save(staffA);
        AwaitHelper.waitUntil(() -> {
            sessionRegistry.sweepExpiredAndRevokedSessions();
            return !staffSession.isConnected() || staffDisconnected.getCount() == 0;
        }, 5000);
        assertThat(staffSession.isConnected()).isFalse();

        // Trigger another mutation: only Owner A receives it; revoked Manager A & suspended Staff A receive ZERO
        holdService.createHold(holdReq(groundA1.getId(), ist(futureDate, 18, 0), ist(futureDate, 19, 0)), customer.getId(), "ws-h2-" + UUID.randomUUID());
        assertThat(ownerA1Msgs.poll(5, TimeUnit.SECONDS)).contains("HOLD_CREATED");
        assertThat(managerA1Msgs.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(staffA1Msgs.poll(300, TimeUnit.MILLISECONDS)).isNull();

        // 7. Reconnect Owner A after disconnect
        ownerSession.disconnect();
        StompSession reconnected = connectWithToken(stompClient, tokenOwnerA, "http://localhost:3000");
        assertThat(reconnected.isConnected()).isTrue();
        BlockingQueue<String> reconnectedMsgs = new LinkedBlockingQueue<>();
        subscribeRaw(reconnected, topicA1, reconnectedMsgs);
        holdService.createHold(holdReq(groundA1.getId(), ist(futureDate, 19, 0), ist(futureDate, 20, 0)), customer.getId(), "ws-h3-" + UUID.randomUUID());
        assertThat(reconnectedMsgs.poll(5, TimeUnit.SECONDS)).contains("HOLD_CREATED");

        reconnected.disconnect();
        ownerBSession.disconnect();
    }

    private void assertSubscriptionRejected(WebSocketStompClient client, String token, String destination) throws Exception {
        CountDownLatch errorOrClose = new CountDownLatch(1);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        StompSession session = connectWithTokenAndHandler(client, token, new StompSessionHandlerAdapter() {
            @Override
            public void handleException(StompSession s, StompCommand cmd, StompHeaders h, byte[] p, Throwable ex) {
                errorOrClose.countDown();
            }
            @Override
            public void handleTransportError(StompSession s, Throwable ex) {
                errorOrClose.countDown();
            }
        });
        session.subscribe(destination, new StompFrameHandler() {
            @Override public Type getPayloadType(StompHeaders headers) { return byte[].class; }
            @Override public void handleFrame(StompHeaders headers, Object payload) {
                received.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
        assertThat(errorOrClose.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(received).isEmpty();
    }

    private void subscribeRaw(StompSession session, String destination, BlockingQueue<String> queue) {
        session.subscribe(destination, new StompFrameHandler() {
            @Override public Type getPayloadType(StompHeaders headers) { return byte[].class; }
            @Override public void handleFrame(StompHeaders headers, Object payload) {
                queue.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
    }

    private WebSocketStompClient createStompClient() {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        return client;
    }

    private String wsUrl() {
        return "ws://localhost:" + port + "/ws";
    }

    private StompSession connectWithToken(WebSocketStompClient client, String token, String origin) throws Exception {
        StompHeaders stompHeaders = new StompHeaders();
        stompHeaders.add("Authorization", "Bearer " + token);
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin(origin);
        return client.connectAsync(wsUrl(), wsHeaders, stompHeaders, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    private StompSession connectWithTokenAndHandler(
            WebSocketStompClient client, String token, StompSessionHandler handler) throws Exception {
        StompHeaders stompHeaders = new StompHeaders();
        stompHeaders.add("Authorization", "Bearer " + token);
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin("http://localhost:3000");
        return client.connectAsync(wsUrl(), wsHeaders, stompHeaders, handler)
                .get(5, TimeUnit.SECONDS);
    }

    private void connectWithoutAuthHeader(WebSocketStompClient client) throws Exception {
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin("http://localhost:3000");
        client.connectAsync(wsUrl(), wsHeaders, new StompHeaders(), new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    private User saveUser(String email, String name, RoleType role, AccountStatus status) {
        User u = new User(email, name, "hash");
        u.setAccountStatus(status);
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

    private static class AwaitHelper {
        static void waitUntil(Callable<Boolean> condition, long timeoutMs) throws Exception {
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < deadline) {
                if (Boolean.TRUE.equals(condition.call())) return;
                Thread.sleep(100);
            }
        }
    }
}
