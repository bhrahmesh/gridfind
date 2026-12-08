package com.grydfynd.security.websocket;

import java.security.Principal;
import java.time.Instant;
import java.util.UUID;

/**
 * Authenticated principal bound to a STOMP WebSocket session.
 */
public record StompPrincipal(
        UUID userId,
        String email,
        Instant tokenExpiresAt
) implements Principal {

    @Override
    public String getName() {
        return userId.toString();
    }
}
