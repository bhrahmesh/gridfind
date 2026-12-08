# GrydFynd — Real-Time WebSocket Calendar Synchronization (Milestone 7B)

> **Milestone:** M7B (Spring WebSocket + STOMP + Transactional Domain Events)  
> **Guiding Principle:** Calendar is King — PostgreSQL `inventory_reservations` remains the sole inventory & concurrency authority. WebSocket is strictly an invalidation notification channel, never a booking command channel.

---

## 1. End-to-End Architecture

```
Transactional Mutation (@Transactional)
  └─ BookingHoldService / BookingConfirmationService / BookingCancellationService
     / ReservationExpiryService / MaintenanceService / Venue & Ground Config
  └─ PostgreSQL commits inventory_reservations + audit/details
  └─ ApplicationEventPublisher.publishEvent(CalendarChangedEvent)
        │
        ▼ (Strictly after PostgreSQL commit: @TransactionalEventListener(AFTER_COMMIT))
CalendarEventListener → CalendarNotificationPublisher
  └─ SimpMessagingTemplate.convertAndSend("/topic/tenants/{tenantId}/venues/{venueId}/calendar")
        │
        ▼ (Authorized STOMP subscribers via WebSocketSessionRegistry)
Frontend useCalendarRealtime
  └─ Validate schema + bounded eventId dedup + half-open interval relevance
  └─ Debounced/coalesced (350ms, max 1500ms) → useOwnerCalendar REST refetch
  └─ Updated Calendar + Operational Summary + Open Details Drawer
```

---

## 2. WebSocket & STOMP Configuration (`WebSocketConfig.java`)

- **Endpoint:** Native WebSocket at `/ws` (no SockJS fallback; avoids legacy HTTP transport overhead).
- **Allowed Origins:** Explicitly bound to `grydfynd.cors.allowed-origins` (defaults to `http://localhost:3000`; never unrestricted `*`).
- **Broker Prefixes:** Simple in-memory broker on `/topic`, application prefix `/app`, user prefix `/user`.
- **Venue-Scoped Topic:**
  ```text
  /topic/tenants/{tenantId}/venues/{venueId}/calendar
  ```
- **Limits & Heartbeats:** `10s / 10s` heartbeats (`ws-heartbeat-*` scheduler), `64 KB` max STOMP message size, `512 KB` send buffer, `15s` send timeout, max `1000` concurrent sessions (`10` per user).

---

## 3. Authentication vs. HTTP Upgrade & Authorization (`StompAuthenticationInterceptor` & `StompAuthorizationInterceptor`)

### HTTP Upgrade vs. STOMP Session Auth
- Browsers cannot attach arbitrary `Authorization` HTTP headers to native `new WebSocket(...)` upgrade requests. Therefore `/ws` permits the HTTP upgrade handshake (`SecurityConfig.java`), subject to strict `Origin` checking by Spring's `OriginHandshakeInterceptor`.
- Authentication occurs **inside the STOMP `CONNECT` frame** via `Authorization: Bearer <access-token>`, keeping JWTs out of URL query strings (preventing server/proxy access-log leaks) and keeping refresh tokens strictly inside `HttpOnly` cookies.
- Application-wide CSRF remains disabled only as already configured for stateless JWT REST APIs; client-originated STOMP `SEND` frames are rejected unconditionally.

### `CONNECT` Validation (`StompAuthenticationInterceptor`)
1. Requires exactly one `Authorization: Bearer <token>` native header.
2. Verifies HMAC-SHA256 signature, expiration, and `issuer` via `JwtService.extractClaims(token)` (`.requireIssuer(issuer)`).
3. Loads `User` and verifies `AccountStatus.ACTIVE` and `deletedAt == null`.
4. Registers `StompPrincipal(userId, email, tokenExpiresAt)` and tracks the session in `WebSocketSessionRegistry`.

### Deny-by-Default `SUBSCRIBE` & `SEND` Authorization (`StompAuthorizationInterceptor`)
- **`SEND`:** All client `SEND` frames are rejected (`AccessDeniedException`), preventing clients from forging `/topic/**` calendar updates.
- **`SUBSCRIBE`:** Strictly matches UUID regex `^/topic/tenants/{uuid}/venues/{uuid}/calendar$`. Rejects wildcards (`*`, `#`), `/user/**`, and arbitrary destinations.
- Reuses `TenantAccessService.requireCalendarReadAccess(userId, tenantId)` (`VENUE_OWNER`, `VENUE_MANAGER`, `GROUND_STAFF`, or `PLATFORM_ADMIN` per existing policy) AND verifies `Venue` belongs to `tenantId` with `TenantStatus.ACTIVE`.

---

## 4. Session Expiration & Membership Revocation (`WebSocketSessionRegistry`)

- Active `WebSocketSession` handles are tracked alongside `tokenExpiresAt` and `subscribedTenantIds`.
- **Immediate Revocation:** `TenantService.revokeStaff` emits `TenantMembershipRevokedEvent` (`AFTER_COMMIT`) → `CalendarEventListener` immediately invalidates and closes all WebSocket sessions for that `(tenantId, userId)` with close code `4403`.
- **Periodic Authorization & Token Sweep (`5s` default):** `sweepExpiredAndRevokedSessions()` closes sessions whose JWT has expired (`4401`), whose user account was suspended/deleted (`4403`), or whose tenant/membership became inactive (`4403`). Maximum out-of-band suspension/expiry lag is bounded by `grydfynd.websocket.session-sweep-interval-ms` (`5000ms`), while outbound `ChannelInterceptor` also drops any `MESSAGE` frame targeting an expired/invalidated session before transmission.

---

## 5. Transactional Domain Events & Integrated Mutation Paths

- **Event Model:** Immutable `CalendarChangedEvent` → `CalendarChangeNotification` (`schemaVersion: 1`, `eventId`, `type`, `tenantId`, `venueId`, `groundId`, `reservationId`, `affectedFrom`, `affectedTo`, `previousFrom`, `previousTo`, `fullVenueInvalidation`, `occurredAt`). Zero JPA entities, zero customer PII.
- **Strictly `AFTER_COMMIT`:** `CalendarEventListener` uses `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` without `fallbackExecution`. Rolled-back transactions, 409 GiST rejections, and unauthorized attempts never emit notifications. Broker failures are caught inside `CalendarNotificationPublisher` so committed database changes are never rolled back.
- **Integrated Paths:**
  - `BookingHoldService`: `HOLD_CREATED` (suppressed on idempotent replays) + `HOLD_EXPIRED` for lazy stale-hold cleanup.
  - `AssistedBookingService` (M8): `BOOKING_CREATED` for direct confirmed multi-channel POS bookings (`WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`; zero guest PII or payment amounts in STOMP payloads).
  - `OfflinePaymentService` (M8): `PAYMENT_RECORDED` minimal invalidation on subsequent balance collections.
  - `BookingConfirmationService`: `BOOKING_CONFIRMED`.
  - `BookingCancellationService`: `HOLD_CANCELLED` / `BOOKING_CANCELLED` (customer & owner paths).
  - `ReservationExpiryService`: `HOLD_EXPIRED` across scheduled expiry batches.
  - `MaintenanceService`: `MAINTENANCE_CREATED`, `MAINTENANCE_UPDATED` (both previous & new intervals), `MAINTENANCE_RELEASED`, and `HOLD_EXPIRED` on lazy cleanup.
  - `OperatingHoursService`, `GroundService`, `VenueService`: `VENUE_CONFIG_UPDATED` (`fullVenueInvalidation = true`).

### Example STOMP Notification Payload
```json
{
  "schemaVersion": 1,
  "eventId": "f2a4a82a-7b25-44c0-9cb5-f38f82114b4f",
  "type": "MAINTENANCE_UPDATED",
  "tenantId": "37bdf510-bf84-4693-8342-fce08ef55436",
  "venueId": "1826d610-bad0-4bd7-8e57-10c45dd06d4d",
  "groundId": "c9a4bdae-3836-43c9-9c10-2d2d08e9388a",
  "reservationId": "875a04cb-88cf-45dd-9a83-8b88d29d62a0",
  "affectedFrom": "2026-12-15T10:30:00Z",
  "affectedTo": "2026-12-15T11:30:00Z",
  "previousFrom": "2026-12-15T08:30:00Z",
  "previousTo": "2026-12-15T09:30:00Z",
  "fullVenueInvalidation": false,
  "occurredAt": "2026-12-01T03:57:01.226Z"
}
```

---

## 6. Frontend Synchronization Lifecycle

- **Single STOMP Connection (`useCalendarRealtime.ts` & `stompClient.ts`):** Controlled lifecycle with React Strict Mode cleanup, topic re-subscription on venue switch without tearing down the socket, and logout/unmount teardown.
- **Reconnection & Token Refresh:** Exponential backoff with jitter (`1s → 2s → 4s → 8s → 16s → max 30s`), coordinated with `AuthProvider.refreshSession()` (single-flight deduplicated cookie refresh). Permanent `4403` rejections stop reconnecting cleanly. On reconnection, triggers an immediate REST calendar & summary refetch.
- **Debouncing & Coalescing (`useOwnerCalendar.ts`):** Coalesces notification bursts over `350ms` (max `1500ms` bounded wait), tracks `pendingDirtyRef` during in-flight REST requests, and guards against stale responses with `AbortController` + scope/request sequence tracking.
- **Connection-Aware REST Polling:** `60s` periodic reconciliation when `Live Sync`, `30s` automatic fallback when disconnected/polling, paused when `document.hidden`.
- **Connection Status UI (`CalendarConnectionStatus.tsx`):** `Live Sync`, `Connecting…`, `Reconnecting…`, `Polling Fallback (30s)`, `Offline`, `Session Expired`, plus stale snapshot indicators.

---

## 7. Delivery Guarantees, Deployment & Horizontal Scaling

### Current Single-Instance Guarantees & Limitations
Spring's simple in-memory STOMP broker and `@TransactionalEventListener` provide **best-effort, at-most-once per-process** notifications:
- No durable event persistence or replay across disconnects.
- No guaranteed delivery across backend restarts or multiple horizontal backend instances.
- **Recovery Mechanism:** Every reconnect, browser tab visibility resume, local mutation, and periodic reconciliation (`60s` live / `30s` fallback) fetches authoritative PostgreSQL state via REST.

### Production Reverse Proxy & Load Balancer Requirements (Future Deployment)
- Forward HTTP/1.1 `Upgrade: websocket` and `Connection: Upgrade` headers (`proxy_http_version 1.1` in Nginx).
- Terminate TLS (`wss://`) at the edge/ALB and configure idle timeouts `> 60s` (above the `10s` STOMP heartbeat interval).
- Restrict `CORS_ALLOWED_ORIGINS` strictly to production frontend origins.

### Horizontal Scaling Path (Deferred Beyond M7B)
- **Best-effort multi-instance fan-out:** Replace or bridge `CalendarNotificationPublisher` with **Redis Pub/Sub**.
- **Broker-backed multi-instance STOMP:** Configure `enableStompBrokerRelay` backed by **RabbitMQ** (with `rabbitmq_stomp`).
- **Durable guaranteed delivery:** Persist `outbox_events` inside the domain transaction and relay asynchronously to RabbitMQ/WebSocket.
