package com.grydfynd.security.websocket;

import com.grydfynd.auth.enums.TenantStatus;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.venue.entity.Venue;
import com.grydfynd.venue.repository.VenueRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deny-by-default STOMP authorization interceptor.
 * Only permits SUBSCRIBE to authorized /topic/tenants/{tenantId}/venues/{venueId}/calendar
 * destinations and rejects all client-originated SEND frames.
 */
@Component
public class StompAuthorizationInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompAuthorizationInterceptor.class);

    private static final Pattern CALENDAR_TOPIC_PATTERN = Pattern.compile(
            "^/topic/tenants/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"
                    + "/venues/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})/calendar$");

    private final TenantAccessService tenantAccessService;
    private final VenueRepository venueRepository;
    private final WebSocketSessionRegistry sessionRegistry;

    public StompAuthorizationInterceptor(
            TenantAccessService tenantAccessService,
            VenueRepository venueRepository,
            WebSocketSessionRegistry sessionRegistry) {
        this.tenantAccessService = tenantAccessService;
        this.venueRepository = venueRepository;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    @Transactional(readOnly = true)
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command) || StompCommand.DISCONNECT.equals(command)
                || StompCommand.UNSUBSCRIBE.equals(command)) {
            return message;
        }

        if (StompCommand.SEND.equals(command)) {
            throw new AccessDeniedException("Client-to-server STOMP messages are not permitted.");
        }

        if (!StompCommand.SUBSCRIBE.equals(command)) {
            throw new AccessDeniedException("Unsupported STOMP command: " + command);
        }

        if (!(accessor.getUser() instanceof StompPrincipal principal)) {
            sessionRegistry.recordRejectedSubscription();
            throw new AccessDeniedException("Authentication required to subscribe.");
        }

        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            sessionRegistry.recordRejectedSubscription();
            throw new AccessDeniedException("Subscription destination is required.");
        }

        Matcher matcher = CALENDAR_TOPIC_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            sessionRegistry.recordRejectedSubscription();
            log.debug("Rejected malformed/unsupported STOMP destination: {}", destination);
            throw new AccessDeniedException("Unsupported subscription destination.");
        }

        UUID tenantId = UUID.fromString(matcher.group(1));
        UUID venueId = UUID.fromString(matcher.group(2));

        try {
            tenantAccessService.requireCalendarReadAccess(principal.userId(), tenantId);

            Venue venue = venueRepository.findByIdActive(venueId)
                    .orElseThrow(() -> new AccessDeniedException("Venue not found or inactive."));

            if (!venue.getTenant().getId().equals(tenantId)) {
                throw new AccessDeniedException("Venue does not belong to the requested tenant.");
            }
            if (venue.getTenant().getTenantStatus() != TenantStatus.ACTIVE) {
                throw new AccessDeniedException("Tenant facility is not active.");
            }
        } catch (RuntimeException ex) {
            sessionRegistry.recordRejectedSubscription();
            if (ex instanceof AccessDeniedException) {
                throw ex;
            }
            throw new AccessDeniedException("Subscription authorization failed.");
        }

        if (accessor.getSessionId() != null) {
            sessionRegistry.recordTenantSubscription(accessor.getSessionId(), tenantId);
        }
        return message;
    }
}
