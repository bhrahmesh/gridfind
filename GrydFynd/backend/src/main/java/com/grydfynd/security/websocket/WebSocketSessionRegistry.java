package com.grydfynd.security.websocket;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.enums.MembershipStatus;
import com.grydfynd.auth.enums.RoleType;
import com.grydfynd.auth.enums.TenantStatus;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantMembershipRepository;
import com.grydfynd.tenant.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tracks active WebSocket transport sessions, enforces connection limits,
 * expires stale JWT sessions, and enables immediate disconnection when
 * tenant membership or account access is revoked.
 */
@Component
public class WebSocketSessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionRegistry.class);

    @Value("${grydfynd.websocket.max-total-sessions:1000}")
    private int maxTotalSessions;

    @Value("${grydfynd.websocket.max-sessions-per-user:10}")
    private int maxSessionsPerUser;

    private final UserRepository userRepository;
    private final TenantMembershipRepository membershipRepository;
    private final TenantRepository tenantRepository;

    private final ConcurrentHashMap<String, WebSocketSession> transportSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionState> sessionStates = new ConcurrentHashMap<>();

    private final AtomicLong successfulConnections = new AtomicLong();
    private final AtomicLong rejectedConnections = new AtomicLong();
    private final AtomicLong activeSubscriptions = new AtomicLong();
    private final AtomicLong rejectedSubscriptions = new AtomicLong();
    private final AtomicLong invalidatedSessions = new AtomicLong();

    public WebSocketSessionRegistry(
            UserRepository userRepository,
            TenantMembershipRepository membershipRepository,
            TenantRepository tenantRepository) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.tenantRepository = tenantRepository;
    }

    public static class SessionState {
        private final String sessionId;
        private final UUID userId;
        private final Instant tokenExpiresAt;
        private final Set<UUID> subscribedTenantIds = ConcurrentHashMap.newKeySet();
        private volatile boolean invalidated = false;

        public SessionState(String sessionId, UUID userId, Instant tokenExpiresAt) {
            this.sessionId = sessionId;
            this.userId = userId;
            this.tokenExpiresAt = tokenExpiresAt;
        }

        public String getSessionId() { return sessionId; }
        public UUID getUserId() { return userId; }
        public Instant getTokenExpiresAt() { return tokenExpiresAt; }
        public Set<UUID> getSubscribedTenantIds() { return subscribedTenantIds; }
        public boolean isInvalidated() { return invalidated; }
        public void invalidate() { this.invalidated = true; }
    }

    public void registerTransportSession(WebSocketSession session) {
        if (transportSessions.size() >= maxTotalSessions) {
            rejectedConnections.incrementAndGet();
            closeSafely(session, CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        transportSessions.put(session.getId(), session);
    }

    public void unregisterTransportSession(String sessionId) {
        transportSessions.remove(sessionId);
        sessionStates.remove(sessionId);
    }

    public void authenticateSession(String sessionId, UUID userId, Instant tokenExpiresAt) {
        long userCount = sessionStates.values().stream()
                .filter(s -> !s.isInvalidated() && s.getUserId().equals(userId))
                .count();
        if (userCount >= maxSessionsPerUser) {
            rejectedConnections.incrementAndGet();
            throw new IllegalStateException("Maximum concurrent WebSocket sessions exceeded for user.");
        }
        sessionStates.put(sessionId, new SessionState(sessionId, userId, tokenExpiresAt));
        successfulConnections.incrementAndGet();
    }

    public void recordTenantSubscription(String sessionId, UUID tenantId) {
        SessionState state = sessionStates.get(sessionId);
        if (state != null) {
            state.getSubscribedTenantIds().add(tenantId);
            activeSubscriptions.incrementAndGet();
        }
    }

    public void recordRejectedConnection() {
        rejectedConnections.incrementAndGet();
    }

    public void recordRejectedSubscription() {
        rejectedSubscriptions.incrementAndGet();
    }

    public boolean isSessionValid(String sessionId) {
        SessionState state = sessionStates.get(sessionId);
        if (state == null || state.isInvalidated()) {
            return false;
        }
        if (Instant.now().isAfter(state.getTokenExpiresAt())) {
            invalidateAndClose(sessionId, new CloseStatus(4401, "Access token expired"));
            return false;
        }
        return true;
    }

    public void closeSessionsForUser(UUID userId, String reason) {
        for (SessionState state : sessionStates.values()) {
            if (state.getUserId().equals(userId)) {
                invalidateAndClose(state.getSessionId(), new CloseStatus(4403, reason));
            }
        }
    }

    public void closeSessionsForTenantUser(UUID tenantId, UUID userId, String reason) {
        for (SessionState state : sessionStates.values()) {
            if (state.getUserId().equals(userId)
                    && (state.getSubscribedTenantIds().isEmpty() || state.getSubscribedTenantIds().contains(tenantId))) {
                invalidateAndClose(state.getSessionId(), new CloseStatus(4403, reason));
            }
        }
    }

    public void closeSessionsForTenant(UUID tenantId, String reason) {
        for (SessionState state : sessionStates.values()) {
            if (state.getSubscribedTenantIds().contains(tenantId)) {
                invalidateAndClose(state.getSessionId(), new CloseStatus(4403, reason));
            }
        }
    }

    /**
     * Enforces JWT expiry and checks account/membership/tenant status on active WebSocket sessions.
     * Ensures revoked/suspended accounts cannot continue receiving updates even if changed out-of-band.
     */
    @Scheduled(fixedDelayString = "${grydfynd.websocket.session-sweep-interval-ms:5000}")
    @Transactional(readOnly = true)
    public void sweepExpiredAndRevokedSessions() {
        if (sessionStates.isEmpty()) {
            return;
        }

        Instant now = Instant.now();
        for (SessionState state : List.copyOf(sessionStates.values())) {
            if (state.isInvalidated()) {
                continue;
            }
            if (now.isAfter(state.getTokenExpiresAt())) {
                invalidateAndClose(state.getSessionId(), new CloseStatus(4401, "Access token expired"));
                continue;
            }

            Optional<User> userOpt = userRepository.findById(state.getUserId());
            if (userOpt.isEmpty() || userOpt.get().getDeletedAt() != null
                    || userOpt.get().getAccountStatus() != AccountStatus.ACTIVE) {
                invalidateAndClose(state.getSessionId(), new CloseStatus(4403, "Account inactive"));
                continue;
            }

            User user = userOpt.get();
            boolean isPlatformAdmin = user.getGlobalRoles().contains(RoleType.PLATFORM_ADMIN);
            for (UUID tenantId : state.getSubscribedTenantIds()) {
                Optional<Tenant> tenantOpt = tenantRepository.findByIdActive(tenantId);
                if (tenantOpt.isEmpty() || tenantOpt.get().getTenantStatus() != TenantStatus.ACTIVE) {
                    invalidateAndClose(state.getSessionId(), new CloseStatus(4403, "Tenant inactive"));
                    break;
                }
                if (!isPlatformAdmin) {
                    boolean activeMember = membershipRepository
                            .findByTenantIdAndUserIdAndStatus(tenantId, user.getId(), MembershipStatus.ACTIVE)
                            .isPresent();
                    if (!activeMember) {
                        invalidateAndClose(state.getSessionId(), new CloseStatus(4403, "Membership revoked"));
                        break;
                    }
                }
            }
        }
    }

    private void invalidateAndClose(String sessionId, CloseStatus status) {
        SessionState state = sessionStates.get(sessionId);
        if (state != null && !state.isInvalidated()) {
            state.invalidate();
            invalidatedSessions.incrementAndGet();
        }
        WebSocketSession ws = transportSessions.remove(sessionId);
        if (ws != null) {
            closeSafely(ws, status);
        }
    }

    private void closeSafely(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException ex) {
            log.debug("Failed to close WebSocket session {}: {}", session.getId(), ex.getMessage());
        }
    }

    public int getActiveSessionCount() { return transportSessions.size(); }
    public long getSuccessfulConnections() { return successfulConnections.get(); }
    public long getRejectedConnections() { return rejectedConnections.get(); }
    public long getActiveSubscriptions() { return activeSubscriptions.get(); }
    public long getRejectedSubscriptions() { return rejectedSubscriptions.get(); }
    public long getInvalidatedSessions() { return invalidatedSessions.get(); }
}
