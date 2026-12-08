package com.grydfynd.security.websocket;

import com.grydfynd.auth.entity.User;
import com.grydfynd.auth.enums.AccountStatus;
import com.grydfynd.auth.repository.UserRepository;
import com.grydfynd.auth.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Authenticates STOMP CONNECT frames using the existing JWT service and rejects
 * any subsequent frames whose STOMP session is missing, expired, or invalidated.
 */
@Component
public class StompAuthenticationInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompAuthenticationInterceptor.class);

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final WebSocketSessionRegistry sessionRegistry;

    public StompAuthenticationInterceptor(
            JwtService jwtService,
            UserRepository userRepository,
            WebSocketSessionRegistry sessionRegistry) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        String sessionId = accessor.getSessionId();
        StompCommand command = accessor.getCommand();

        if (StompCommand.CONNECT.equals(command)) {
            authenticateConnect(accessor, sessionId);
            return message;
        }

        if (StompCommand.DISCONNECT.equals(command)) {
            if (sessionId != null) {
                sessionRegistry.unregisterTransportSession(sessionId);
            }
            return message;
        }

        if (!(accessor.getUser() instanceof StompPrincipal principal)) {
            throw new AccessDeniedException("Unauthenticated STOMP session.");
        }

        if (sessionId == null || !sessionRegistry.isSessionValid(sessionId)
                || Instant.now().isAfter(principal.tokenExpiresAt())) {
            throw new AccessDeniedException("STOMP session expired or revoked.");
        }

        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor, String sessionId) {
        List<String> authHeaders = accessor.getNativeHeader("Authorization");
        if (authHeaders == null || authHeaders.size() != 1) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Missing or invalid Authorization header in STOMP CONNECT.");
        }

        String rawHeader = authHeaders.get(0);
        if (rawHeader == null || !rawHeader.startsWith("Bearer ") || rawHeader.length() <= 7) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Malformed Bearer token in STOMP CONNECT.");
        }

        String token = rawHeader.substring(7).trim();
        Claims claims;
        try {
            claims = jwtService.extractClaims(token);
        } catch (JwtException | IllegalArgumentException ex) {
            sessionRegistry.recordRejectedConnection();
            log.debug("Rejected STOMP CONNECT due to invalid JWT: {}", ex.getMessage());
            throw new AccessDeniedException("Invalid or expired JWT access token.");
        }

        Date expiration = claims.getExpiration();
        if (expiration == null || expiration.toInstant().isBefore(Instant.now())) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Expired JWT access token.");
        }

        UUID userId;
        try {
            userId = UUID.fromString(claims.getSubject());
        } catch (IllegalArgumentException ex) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Invalid JWT subject.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> {
                    sessionRegistry.recordRejectedConnection();
                    return new AccessDeniedException("User account not found.");
                });

        if (user.getDeletedAt() != null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Account is suspended or inactive.");
        }

        if (sessionId == null) {
            sessionRegistry.recordRejectedConnection();
            throw new AccessDeniedException("Missing WebSocket session identifier.");
        }

        sessionRegistry.authenticateSession(sessionId, userId, expiration.toInstant());
        accessor.setUser(new StompPrincipal(userId, user.getEmail(), expiration.toInstant()));
    }
}
