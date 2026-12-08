# GrydFynd — Development Log

## 2026-12-01 — Milestone 8: Staff POS, Guest Customers & Multi-Channel Booking Management

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migration (`V8__assisted_bookings_and_guest_customers.sql`):**
   - Relaxed `booking_details.customer_id` to `NULL` for unregistered guest bookings without shadow `users` accounts; added `customer_name`, `customer_phone`, `customer_email`, `created_by_user_id`, `operational_notes`, `external_platform_name`, and `external_booking_reference` with safe backfills and `uq_booking_external_ref_tenant`.
   - Created `payment_records` (`CASH`, `UPI_OFFLINE`, `STAFF_RECORDED`, `RECORDED`/`VOIDED`, integer paise `> 0`) plus idempotency index `uq_payment_record_idempotency`.
   - Added `tenant_memberships.can_collect_offline_payments` and `staff_ground_assignments`.

2. **Shared Reservation Acquisition & Assisted Booking Domain (`com.grydfynd.booking`, `com.grydfynd.pos`):**
   - Extracted `ReservationAcquisitionService` shared by `BookingHoldService` and `AssistedBookingService` across `WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, and manual `EXTERNAL`, enforcing PostgreSQL GiST exclusion (`23P01` & `40P01` → `409 Conflict`), server-authoritative pricing (`PriceChangedException` on quote drift), `15m` current-slot `WALK_IN` grace, and lazy stale-hold expiry.
   - Added `PosController` & `PosQueryService` (`/api/v1/tenants/{tenantId}/pos/venues`, `/availability`, `/quote`, `/customers/lookup`, `/bookings`, `/bookings/{id}`, `/bookings/{id}/cancel`, `/summary`) with `TenantAccessService` ground assignments, explicit payment permissions, and `GROUND_STAFF` financial summary redaction.

3. **Offline Payment Recording & Integrity (`com.grydfynd.payment`):**
   - Implemented `OfflinePaymentService` & `OfflinePaymentController` supporting initial & subsequent `CASH`/`UPI_OFFLINE` collections, derived `UNPAID`/`PARTIALLY_PAID`/`PAID` states, strict `inventory_reservations -> booking_details` `FOR UPDATE` locking, persistent idempotency, and safe rejection of paid-booking cancellation (`collectedPaise > 0`) pending M9 refunds.

4. **Calendar, Real-Time WebSocket & Staff POS Frontend (`Next.js 14 App Router`):**
   - Updated `CalendarQueryRepository`, `CalendarQueryService`, `calendarRealtime.ts` (`BOOKING_CREATED`, `PAYMENT_RECORDED`), `CalendarToolbar` (`+ Create Booking`), `AssistedBookingModal`, and `ReservationDetailsDrawer`.
   - Built `/staff/pos` (`PosWorkspace`), `/staff/bookings` (`PosBookingHistory`), `/staff/bookings/[bookingId]` (payment collection & printable non-tax `BookingReceipt`), `/staff/calendar`, and upgraded `/staff/dashboard`.

5. **Verification & Quality Gate:**
   - Backend `mvn clean package`: **21/21 JUnit 5 PostgreSQL integration & concurrency tests passed** (`0` failures, `0` errors, `0` skipped).
   - Playwright Chromium E2E (`npm run test:e2e`): **3/3 tests passed** (`0` failed).
   - Frontend `tsc --noEmit`, `next lint`, and `next build`: **0 errors** across all 27 routes.

---

## 2026-12-01 — Milestone 7B: Real-Time WebSocket Calendar Synchronization

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **WebSocket & STOMP Infrastructure (`WebSocketConfig`, `SecurityConfig`, `JwtService`):**
   - Added `spring-boot-starter-websocket` to `pom.xml` and native `/ws` WebSocket endpoint (no SockJS) restricted via explicit `grydfynd.cors.allowed-origins` (`CORS_ALLOWED_ORIGINS`).
   - Enforced `.requireIssuer(issuer)` inside `JwtService.extractClaims`, bounded STOMP frame sizes (`64 KB` incoming, `512 KB` send buffer, `15s` send timeout), `10s / 10s` heartbeats, and outbound destination session filtering.

2. **STOMP Security, Deny-by-Default Topic ACL & Session Eviction (`com.grydfynd.security.websocket`):**
   - `StompAuthenticationInterceptor`: Validates `Authorization: Bearer <accessToken>` on STOMP `CONNECT` (`AccountStatus.ACTIVE`, `deletedAt == null`), binds `StompPrincipal`, and registers sessions in `WebSocketSessionRegistry`.
   - `StompAuthorizationInterceptor`: Enforces strict UUID regex `^/topic/tenants/{uuid}/venues/{uuid}/calendar$`, reuses `TenantAccessService.requireCalendarReadAccess` + venue ownership + `TenantStatus.ACTIVE`, and unconditionally rejects client `SEND` frames.
   - `WebSocketSessionRegistry`: Limits `1000` global / `10` per-user sessions, closes immediately (`4403`) on `TenantMembershipRevokedEvent`, and sweeps expired JWTs (`4401`) or revoked/suspended accounts (`4403`) every `5s`.

3. **Transactional `AFTER_COMMIT` Domain Event Pipeline (`com.grydfynd.calendar.realtime`):**
   - Created `CalendarChangedEvent`, `CalendarChangeNotification` (`schemaVersion: 1`, `eventId`, half-open `affectedFrom`/`affectedTo` and `previousFrom`/`previousTo`, zero PII), `CalendarNotificationPublisher`, `CalendarEventListener` (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`), and `TenantMembershipRevokedEvent`.
   - Integrated across `BookingHoldService`, `BookingConfirmationService`, `BookingCancellationService`, `ReservationExpiryService`, `MaintenanceService`, `OperatingHoursService`, `GroundService`, `VenueService`, and `TenantService`.

4. **Frontend STOMP Client, Reconciliation & Connection UI (`frontend/src`):**
   - Created `types/realtime.ts`, `lib/realtime/reconnectPolicy.ts`, `lib/realtime/calendarRealtime.ts`, `lib/realtime/stompClient.ts`, `hooks/useCalendarRealtime.ts`, and `components/calendar/CalendarConnectionStatus.tsx`.
   - Added single-flight `refreshSession()` in `AuthProvider.tsx` and coalesced refresh (`350ms` debounce / `1500ms` max wait, `pendingDirtyRef`, `60s` live / `30s` fallback polling) in `useOwnerCalendar.ts` + live indicators across `CalendarToolbar`, `ReservationDetailsDrawer`, `MaintenanceEditModal`, and `OwnerCalendar`.

5. **Verification & Quality Gate:**
   - JUnit 5 + real PostgreSQL (`grydfynd_test`) suite: **17/17 tests passed** (`0` failures, `0` errors, `0` skipped), including `WebSocketSecurityAndStompIntegrationTest` and `RealtimeTransactionalEventIntegrationTest`.
   - Playwright Chromium multi-session E2E (`npm run test:e2e`): **2/2 tests passed** (`0` failed), covering live Owner/Manager sync on customer holds/confirmations, live maintenance create/edit/release, owner cancellation, week/month views, offline reconnect recovery, and membership revocation blocking both WS and REST.
   - Frontend `tsc --noEmit`, `next lint`, and `next build`: **0 errors** across all 23 routes.

---

## 2026-12-01 — Milestone 7A: Unified Owner Calendar & Maintenance Management

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migration (`V7__calendar_and_maintenance.sql`):**
   - Added `maintenance_details` table 1:1 with `inventory_reservations` (`reason`, `notes`, `created_by`, `updated_by`, `released_at`, `released_by`, `release_reason`).
   - Added `idx_maintenance_details_tenant` and `idx_inv_res_tenant_time` for bounded tenant calendar queries.
   - Preserved `inventory_reservations` and `excl_no_overlapping_reservations` as the sole inventory & concurrency authority; `booking_details.customer_id` kept `NOT NULL` until Milestone 8.

2. **Backend Calendar & Maintenance Modules:**
   - Added `TenantAccessService` enforcing active membership, `VENUE_OWNER`/`VENUE_MANAGER`/`GROUND_STAFF` read access, customer contact redaction for `GROUND_STAFF`, operational mutation restriction, and revoked/cross-tenant `403 Forbidden` isolation.
   - Added `InventoryReservationRepository.findByIdForUpdate` (`PESSIMISTIC_WRITE`) for `BookingConfirmationService`, `BookingCancellationService`, and `MaintenanceService` updates/releases.
   - Added `MaintenanceService` + `MaintenanceController` (`/api/v1/grounds/{groundId}/maintenance-blocks`, `/api/v1/maintenance-blocks/{reservationId}`): creation, listing (including released history), editing, and release (`MAINTENANCE → CANCELLED`), rejecting historical intervals and `INACTIVE` grounds, allowing off-hours maintenance without pricing rules, and rolling back cleanly on SQLSTATE `23P01` (`409 Conflict`).
   - Extended `BookingCancellationService.cancelReservationByTenantActor` to share the exact customer cancellation lifecycle without creating a second cancellation path or fake refund state.
   - Implemented `com.grydfynd.calendar` (`CalendarController`, `CalendarQueryService`, `CalendarSummaryService`, `CalendarQueryRepository`) with single-query bounded range projection (`<= 31` days, `<= 50` grounds), venue timezone offset formatting, ground/sport/status/source filtering, and operating-hours-intersected utilization summaries.

3. **Frontend Unified Owner Calendar (`Next.js 14 App Router`):**
   - Created `/owner/calendar` (`OwnerCalendar`, `CalendarToolbar`, `CalendarFilters`, `CalendarSummary`, `CalendarLegend`, `CalendarDayView` multi-ground resource grid, `CalendarWeekView`, `CalendarMonthView`, `ReservationDetailsDrawer`, `MaintenanceBlockModal`, `MaintenanceEditModal`, `OwnerCancellationDialog`) + `useOwnerCalendar` (30s visibility-aware REST polling & stale-request cancellation) + `useCalendarFilters` + venue-timezone `Intl` utilities.

4. **Automated Tests & Quality Gate:**
   - Added `CalendarQueryAndSummaryIntegrationTest` and `MaintenanceAndCancellationIntegrationTest` covering range boundaries, overnight events, timezone conversion, authorization, maintenance CRUD & GiST overlap rejection, multi-threaded PostgreSQL concurrency, owner cancellation, and calendar summaries.
   - All 14/14 JUnit 5 PostgreSQL integration tests passed (`mvn test`: 0 failures, 0 errors, 0 skipped).

---

## 2026-11-30 — Milestone 6: Customer Marketplace, Discovery Engine & Quality Gate

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migration (`V6__marketplace_discovery.sql`):**
   - Enabled `postgis` and `pg_trgm` extensions on PostgreSQL 16.
   - Added `is_published BOOLEAN NOT NULL DEFAULT FALSE`, `location GEOGRAPHY(POINT, 4326)`, GIST spatial index `idx_venues_location`, and `pg_trgm` GIN indexes (`idx_venues_name_trgm`, `idx_venues_city_trgm`).
   - Created `venue_images` table with unique cover image constraint `uq_venue_cover_image`.
   - Verified `V6` applied cleanly to both `grydfynd` (dev) and `grydfynd_test` (test) without modifying `V1`–`V5`.

2. **Backend Discovery Module (`com.grydfynd.discovery`):**
   - Resolved text-block compilation issue and PostgreSQL typed null parameter binding in `VenueDiscoveryRepository`.
   - Public endpoints (`permitAll` GET in `SecurityConfig`):
     - `GET /api/v1/discovery/sports`, `/amenities`, `/cities`, `/venues`, `/venues/{venueId}`, `/venues/{venueId}/grounds`.
   - Filters: text search (`ILIKE` + `pg_trgm` similarity), `city`, `sport`, `minPricePaise`/`maxPricePaise`, `amenityIds` (**AND** semantics: venue must match all selected amenities), PostGIS `ST_DWithin`/`ST_Distance` radius & `DISTANCE_ASC` sorting, and deterministic pagination.
   - **Availability-aware discovery (Mode B):** `date` + `startTime` + `endTime` uses set-based batch queries (`OperatingHoursRepository.findAllByVenueIdIn`, `PricingRuleRepository.findAllActiveByGroundIdIn`, `InventoryReservationRepository.findBlockingReservationsForGrounds`) and `PricingCalculationService` (zero N+1 queries) before pagination.
   - **Geospatial synchronization:** `VenueService.createVenue` and `updateVenue` validate lat/lng pairs and invoke `VenueRepository.syncLocation` (`ST_MakePoint(lng, lat)` SRID 4326).

3. **Frontend Marketplace (`Next.js 14 App Router`):**
   - Homepage (`/`), `/search` (URL-state filters, GPS nearby, availability window, amenities, price, sort, pagination, skeletons, empty/error states), `/venues/[venueId]` (ground selector, `DateSelector`, `AvailabilityGrid`, `409` conflict refresh + `returnUrl` post-login redirect).
   - `npx tsc --noEmit` (0 errors) and `npm run build` (22 routes) succeeded.

4. **Automated Testing Infrastructure (`grydfynd_test`):**
   - Configured isolated PostgreSQL 16 + PostGIS test profile (`src/test/resources/application-test.yml`).
   - Added JUnit 5 + MockMvc + real PostgreSQL integration suites: `GrydFyndApplicationTests`, `AuthAndTenantIntegrationTest`, `InventoryAndBookingIntegrationTest` (including 10-thread concurrency & GiST exclusion across all 4 blocking states), `DiscoveryIntegrationTest`.
   - All 8/8 tests passed (`mvn test`: 0 failures, 0 errors, 0 skipped).

---

## 2026-11-30 — Phase 5: Booking Engine, Reservation Lifecycle & Concurrency Control

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migrations (`V5__booking_details_idempotency_audit.sql`):**
   - `booking_details`: Business metadata 1:1 with `inventory_reservations` (booking reference `GF-XXXXXXXX`, booking source, currency, `price_snapshot_paise`, `confirmed_at`, `cancelled_at`, `cancellation_reason`).
   - `idempotency_records`: Persistent idempotency keyed on `(user_id, operation, idempotency_key)` with SHA-256 `request_fingerprint` and TTL.
   - `reservation_audit_events`: Immutable audit trail of every reservation state transition.
   - Partial index `idx_inv_res_held_expires` on `inventory_reservations(expires_at)` for fast expiry sweeps and `idx_inv_res_created_by` for customer lookups.

2. **Backend Booking Module (`com.grydfynd.booking`):**
   - Entities & Enums: `BookingDetails`, `IdempotencyRecord`, `ReservationAuditEvent`, `BookingSource`, `ActorType`.
   - Repositories: `BookingDetailsRepository`, `IdempotencyRecordRepository`, `ReservationAuditEventRepository`, plus `findExpiredHolds` added to `InventoryReservationRepository`.
   - Services:
     - `BookingHoldService`: Validates active venue/ground, slot duration, lazy-expires stale holds, computes server-authoritative price via `PricingCalculationService`, inserts `HELD` reservation guarded by PostgreSQL GiST exclusion (`DataIntegrityViolationException` → `SlotUnavailableException` 409), persists `BookingDetails`, audit event, and idempotency record.
     - `IdempotencyService`: SHA-256 request fingerprinting, replay of identical requests, `422 Unprocessable Entity` on key reuse with different payload.
     - `BookingConfirmationService`: Dev-only confirmation (`grydfynd.booking.dev-confirmation-enabled`), lazy expiry check, `HELD → CONFIRMED` transition.
     - `BookingCancellationService`: `HELD/CONFIRMED → CANCELLED` transition releasing the GiST slot immediately.
     - `ReservationExpiryService` + `ReservationExpiryScheduler`: Scheduled sweep (`@EnableScheduling`, 15s default) transitioning expired `HELD` rows to `EXPIRED`.
     - `BookingService`: Paginated history and booking detail queries with ownership checks.
   - Controller: `BookingController` (`POST /api/v1/bookings/holds`, `POST /api/v1/bookings/{id}/confirm`, `POST /api/v1/bookings/{id}/cancel`, `GET /api/v1/bookings/me`, `GET /api/v1/bookings/{id}`).
   - Exception handling: `SlotUnavailableException` (409), `InvalidBookingStateException` (409), `IdempotencyConflictException` (422) in `GlobalExceptionHandler`.
   - CORS updated in `SecurityConfig` to allow `Idempotency-Key` header.

3. **Frontend Next.js 14 Integration:**
   - Types (`src/types/booking.ts`) and API client (`src/lib/api/bookings.ts`).
   - Components: `BookingStatusBadge`, `HoldCountdown` (server-clock skew compensated), `BookingSummary`, `CancellationDialog`.
   - Pages: `/checkout/[bookingId]`, `/bookings`, `/bookings/[bookingId]`.
   - Extended `SlotCard` and `AvailabilityGrid` on `/venues/[venueId]/availability` so `AVAILABLE` slots trigger hold creation and redirect to checkout.

---

## 2026-11-29 — Phase 4: Inventory & Availability Engine

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migrations (`V4__inventory_reservations_and_slot_config.sql`):**
   - Configurable `slot_duration_minutes` added to `grounds` (default 60, constraint 1–480).
   - Created authoritative `inventory_reservations` table (UUID PK, tenant FK, ground FK, start_time, end_time, reservation_type, reservation_status, expires_at, created_by FK, notes, timestamps).
   - Performance indexes on `(ground_id, start_time, end_time)`, `(ground_id, reservation_status)`, `(tenant_id)`, and partial index on `expires_at`.
   - PostgreSQL GiST exclusion constraint `excl_no_overlapping_reservations` using `btree_gist`:
     - Restricts: `(ground_id WITH =, tstzrange(start_time, end_time, '[)') WITH &&)`
     - Partial index predicate: `WHERE (reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE'))`
     - Non-blocking statuses (`CANCELLED`, `EXPIRED`) do not conflict.
     - Half-open interval `[)` guarantees back-to-back adjacent bookings succeed without false conflicts.

2. **Backend Domain & Services (`com.grydfynd.inventory`):**
   - Enums: `ReservationType` (`BOOKING_HOLD`, `BOOKING_CONFIRMED`, `MAINTENANCE`, `ADMIN_CLOSURE`), `ReservationStatus` (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`, `CANCELLED`, `EXPIRED`), `SlotStatus` (`AVAILABLE`, `UNAVAILABLE`, `CLOSED`, `UNPRICED`, `PAST`).
   - Entity: `InventoryReservation`.
   - Repository: `InventoryReservationRepository` with query `findBlockingReservations` using half-open time interval logic.
   - `PricingCalculationService`: Deterministic highest-priority pricing rule selection covering slot start time; day-specific rules preferred over wildcard rules.
   - `SlotGenerationService`: Timezone-aware slot generation across venue/ground operating hours, past-time cutoff using `Instant.now()`, blocking reservation overlap checks in a single query, and pricing assignment.
   - `AvailabilityService`: Daily and date-range queries (max 7 days validation).
   - `AvailabilityController`:
     - `GET /api/v1/grounds/{groundId}/availability?date=YYYY-MM-DD`
     - `GET /api/v1/grounds/{groundId}/availability/range?from=YYYY-MM-DD&to=YYYY-MM-DD`
   - Security: Permitted public GET requests in `SecurityConfig` for active grounds.

3. **Frontend Next.js 14 Integration:**
   - Types: `frontend/src/types/availability.ts`.
   - API client: `frontend/src/lib/api/availability.ts`.
   - Reusable components:
     - `SlotCard`: Dynamic status styling (Available, Booked, Closed, No Price, Past) and Rupee price display with timezone formatting.
     - `AvailabilityGrid`: Displays daily slots with summary count.
     - `AvailabilityLegend`: Color-coded legend.
     - `DateSelector`: Day navigation with past-date prevention.
   - Pages:
     - `/owner/venues/[venueId]/availability`: Owner preview page with ground switcher, date selector, and live slot breakdown.
     - `/venues/[venueId]/availability`: Public customer-facing availability view.
     - Added "📅 View Availability" shortcut directly from venue management page.

4. **Verification Matrix:**
   - [PASS] Daily availability endpoint calculates correct slot count based on venue operating hours.
   - [PASS] Pricing rule precedence: Peak night rule (priority 10, ₹1500) overrides regular daytime rule (priority 0, ₹1000).
   - [PASS] Unpriced slots: Windows without active pricing rules correctly marked `UNPRICED`.
   - [PASS] Date range availability (3-day query).
   - [PASS] PostgreSQL GiST exclusion constraint blocks overlapping reservation attempts with exclusion constraint violation error.
   - [PASS] Adjacent back-to-back reservations succeed.
   - [PASS] Reserved slot immediately reflected as `UNAVAILABLE` in availability endpoint.
   - [PASS] Frontend Next.js production build (`npm run build`) succeeded across all 15 routes.

---

## 2026-11-22 — Phase 3: Venue, Ground, Operating Hours & Pricing Management

### Status: ✅ Complete

---

### Key Accomplishments & Deliverables

1. **Database Schema & Migrations (`V3__venues_grounds_operating_hours_pricing.sql`):**
   - Implemented Flyway migration V3 creating 7 relational tables:
     - `sports` (seeded 10 sports: Football, Cricket, Badminton, Basketball, Tennis, Volleyball, Swimming, Pickleball, Table Tennis, Squash).
     - `amenities` (seeded 12 amenities: Parking, Floodlights, Changing Rooms, Washrooms, Drinking Water, Equipment Rental, First Aid, Showers, Seating Area, Cafeteria, Wi-Fi, Lockers).
     - `venues` (UUID PK, tenant FK, name, slug, description, address lines 1 & 2, city, state, postal code, lat/lng, contact phone/email, timezone, venue_status, timestamps).
     - `venue_amenities` (many-to-many join between venues and amenities).
     - `grounds` (UUID PK, venue FK, tenant FK, sport FK, name, description, ground_type, surface_type, capacity, ground_status, timestamps).
     - `operating_hours` (UUID PK, venue FK, ground FK nullable, day_of_week 1..7, open_time, close_time, is_closed, timestamps).
     - `pricing_rules` (UUID PK, ground FK, sport FK nullable, rule_name, rule_type, day_of_week nullable, start_time, end_time, price_paise > 0, priority, is_active, timestamps).

2. **Backend Domain & Services (`com.grydfynd.venue`):**
   - Enums: `VenueStatus`, `GroundStatus`, `GroundType`, `PricingRuleType`.
   - Entities: `Sport`, `Amenity`, `Venue`, `Ground`, `OperatingHours`, `PricingRule`.
   - Repositories: `SportRepository`, `AmenityRepository`, `VenueRepository`, `GroundRepository`, `OperatingHoursRepository`, `PricingRuleRepository`.
   - Services:
     - `CatalogService`: Retrieves active sports and amenities.
     - `VenueService`: Slug generation, tenant-scoped venue creation, listing, detail lookup, update, and status management.
     - `GroundService`: Ground creation, unique name validation per venue, capacity checks, and status management.
     - `OperatingHoursService`: Validates interval boundaries (`openTime < closeTime`) and prevents overlapping operating windows within the same day.
     - `PricingRuleService`: Integer paise enforcement (`pricePaise > 0`), interval validation (`startTime < endTime`), priority-based conflict detection (rejects ambiguous overlapping rules with identical priority), and deactivation.
   - Controllers:
     - `CatalogController`: `/api/v1/sports`, `/api/v1/amenities`.
     - `VenueController`: `/api/v1/tenants/{tenantId}/venues`, `/api/v1/venues/{venueId}`, `/api/v1/venues/{venueId}/status`, `/api/v1/venues/{venueId}/operating-hours`.
     - `GroundController`: `/api/v1/venues/{venueId}/grounds`, `/api/v1/grounds/{groundId}`, `/api/v1/grounds/{groundId}/status`, `/api/v1/grounds/{groundId}/pricing-rules`, `/api/v1/pricing-rules/{ruleId}`.

3. **Frontend Architecture & Next.js 14 Integration:**
   - Types: `frontend/src/types/venue.ts`.
   - API client modules: `src/lib/api/catalog.ts`, `src/lib/api/venues.ts`, `src/lib/api/grounds.ts`.
   - Pages:
     - `/owner/venues`: Facility switcher, venue cards showing address, status badges, grounds count, and "+ Add New Venue" CTA.
     - `/owner/venues/new`: Create venue form with real-time amenity checkboxes.
     - `/owner/venues/[venueId]`: Venue details overview, amenities pills, grounds table with status badges and "Add Ground" CTA, and interactive weekly operating hours schedule editor.
     - `/owner/venues/[venueId]/edit`: Full edit form for venue attributes.
     - `/owner/venues/[venueId]/grounds/new`: Ground creation form with dynamic sport selection.
     - `/owner/grounds/[groundId]`: Ground details, operational status switcher (`ACTIVE`, `MAINTENANCE`, `INACTIVE`), active pricing rules table (showing rupee values and integer paise), and add pricing rule form with INR to paise conversion.

4. **Verification Matrix:**
   - Live Backend Integration Suite (`verify_phase3_backend_clean.ps1`):
     - [PASS] Public sports catalog query (10 sports returned)
     - [PASS] Public amenities catalog query (12 amenities returned)
     - [PASS] Tenant creation & owner registration
     - [PASS] Venue creation with amenities & slug generation
     - [PASS] Venue listing & detail query
     - [PASS] Venue description & status patch
     - [PASS] Weekly operating hours batch configuration & validation
     - [PASS] Ground creation under venue with sport and capacity
     - [PASS] Ground listing & capacity patch
     - [PASS] Pricing rules creation in integer paise & rupee conversion
     - [PASS] Overlapping ambiguous rule rejection (400 Bad Request)
     - [PASS] Negative price rejection (400 Bad Request)
     - [PASS] Cross-tenant venue listing blocked (403 Forbidden)
     - [PASS] Cross-tenant ground creation blocked (403 Forbidden)
     - [PASS] Pricing rule deactivation
   - Next.js 14 Build Verification:
     - 0 TypeScript errors, 0 ESLint errors.
     - All 13 routes compiled and statically/dynamically generated.
     - All routes verified live with 200 OK.


---

## Milestone 9A: Payment Foundation & Razorpay Integration (2026-12-01)

### Status: ✅ Complete (Simulated / WireMock Verified; Live Razorpay Sandbox BLOCKED — Credentials Required)

- Added `V9__payment_foundation.sql` extending `payment_records` (`STAFF_RECORDED` preserved, `GATEWAY_VERIFIED` and `SIMULATED_DEV` added), `inventory_reservations` bounded deadlines (`original_expires_at`, `payment_deadline_at`), `booking_details.payment_outcome`, `payment_attempts`, `webhook_events`, `payment_compensations`, and `tenant_billing_configs`.
- Implemented `PaymentGateway`, `RazorpayPaymentGateway` (Spring `RestClient` + HMAC-SHA256 verification), `PaymentGatewayRegistry`, `SimulatedPaymentGateway` (`@Profile({"dev","test"})`), `PaymentOrderService`, `PaymentVerificationService`, `WebhookProcessingService`, `PaymentOrchestrationService`, `PaymentRecoveryScheduler`, and bounded `PAYMENT_PENDING` handling in `ReservationExpiryService`.
- Replaced direct dev confirmation UI on `/checkout/[bookingId]` with Razorpay Hosted Checkout + dev simulated checkout (explicitly gated and flagged `SIMULATED_DEV`), page-reload attempt recovery, background polling, disabled gateway messaging, and late-payment compensation notice; fixed `<ProtectedRoute>` mount-order hydration race in `/checkout/[bookingId]` and `/bookings/[bookingId]`.
- Verified **32/32** backend JUnit + PostgreSQL + WireMock tests (`mvn clean package`), **5/5** Playwright E2E specs (Pass A simulated/regression + Pass B disabled gateway), and clean frontend build across 27 routes.

---

## Milestone 9B: Refunds, Payment Reconciliation & Financial Recovery (2026-12-03)

- Added Flyway migration `V10__refunds_and_payment_reconciliation.sql` introducing versioned `cancellation_policies`, `refunds`, `refund_audit_events`, `payment_corrections`, `reconciliation_cases`, and durable lease-based `reconciliation_work_items`.
- Implemented `CancellationPolicyService`, `RefundEligibilityService`, `RefundStateService`, `RefundOrchestrationService`, `OfflineRefundService`, `PaymentCorrectionService`, and refund gateway adapters in `RazorpayPaymentGateway` + `SimulatedPaymentGateway` (explicitly isolated under `@Profile({"dev","test"})`, never colliding on restart via timestamp+UUID tokens).
- Implemented `ReconciliationQueueService`, `ReconciliationClaimService` (`FOR UPDATE SKIP LOCKED` + fenced lease tokens), `ReconciliationRetryPolicy`, `ReconciliationWorker`, `PaymentCompensationService`, `ReconciliationMetricsService` (`/actuator/info` `reconciliation`), and `ReconciliationController`.
- Unlocked paid booking cancellations consistently across online (`BookingCancellationService`), Unified Calendar (`CalendarQueryService` / `CalendarController`), and Staff POS (`PosQueryService` / `PosController`) while enforcing **No Auto Re-acquisition** on late captures.
- Added frontend M9B workflows (`CancellationDialog`, `OwnerCancellationDialog`, `RefundStatusTimeline`, `/owner/refunds`, `/owner/refunds/[refundId]`, `/admin/finance/reconciliation`, POS correction/refund modals) and fixed full-site scan bugs (`venues/[venueId]/availability` public discovery endpoint, `ProtectedRoute` `returnUrl` preservation, `Header` RBAC link parity, `useMemo`/loading-state fixes, `search` query parser guards, and `:3001` -> `:8081` dynamic E2E API base resolution).
- Verified **41/41** backend JUnit 5 + PostgreSQL + WireMock tests (`mvn clean test package`), **6/6** Playwright E2E tests (Pass A **5/5**: `m9b-refunds-reconciliation`, `payment-checkout`, `realtime-calendar` unit + E2E, `staff-pos`; Pass B **1/1**: `disabled-gateway`), and clean `tsc --noEmit`, `next lint`, and `next build` across **30 routes**. Live Razorpay sandbox remains **BLOCKED — CREDENTIALS REQUIRED**.

---

## Milestone 9C: Double-Entry Financial Ledger, Commission, Settlement Accruals & Financial Documents
- Added Flyway migrations `V11__financial_ledger_and_posting.sql`, `V12__commission_and_settlement_accruals.sql`, and `V13__financial_documents.sql` implementing balanced double-entry ledger tables with PostgreSQL immutability/balance triggers, append-only `financial_posting_items`, `commission_policies`/`commission_snapshots`, `settlement_accruals`/`settlement_batches`, `financial_document_sequences`, and `financial_documents` while preserving `Calendar is King` (`excl_no_overlapping_reservations`).
- Built `com.grydfynd.financial` across ledger posting (`LedgerPostingEngine`, `TrialBalanceService`), idempotent `AFTER_COMMIT` (`PROPAGATION_REQUIRES_NEW`) posting workers (`FinancialPostingWorker`, `FinancialEventProcessor`, `HistoricalBackfillService`), proportional refund commission reversal & offline cash isolation (`CommissionCalculationService`, `SettlementAccrualService`, `SettlementBatchService`), sequential Apache PDFBox non-tax document generation (`DocumentNumberService`, `DocumentGenerationService`, `DocumentGenerationWorker`, `PdfGenerationService`), and accounting integrity reconciliation (`AccountingReconciliationService`).
- Built frontend owner & finance workspaces (`BookingDocumentsPanel`, `FinanceSubNav`, `/owner/finance/summary`, `/owner/finance/settlements`, `/owner/finance/documents`, `/admin/finance/ledger`, `/admin/finance/trial-balance`, `/admin/finance/posting-review`) plus Bearer-authenticated Blob PDF download helpers.
- Fixed critical post-commit transaction propagation (`PROPAGATION_REQUIRES_NEW`), multi-tenant `DocumentNumberService` prefix collision resistance, word-wrapped PDF disclosure rendering, Open-In-View L1 cache refresh on generated document DTOs, PostgreSQL native nullable timestamp/UUID parameter casts, and tenant-scoped trial balance / integrity metrics.
- Verified **49/49** backend JUnit 5 + PostgreSQL + WireMock tests (`mvn clean test package`), PostgreSQL `EXPLAIN ANALYZE` sub-millisecond M9C query plans, **7/7** Playwright E2E tests across **6 spec files** (Pass A **6/6**: `m9b-refunds-reconciliation`, `m9c-ledger-commission-documents`, `payment-checkout`, `realtime-calendar` unit + E2E, `staff-pos`; Pass B **1/1**: `disabled-gateway`), and clean `tsc --noEmit`, `next lint`, and `next build` across **36 routes**. Live Razorpay sandbox remains **BLOCKED — CREDENTIALS REQUIRED**.
