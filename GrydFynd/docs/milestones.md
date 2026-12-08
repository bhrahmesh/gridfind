# GrydFynd — Development Milestones

| # | Phase | Status | Target |
|---|-------|--------|--------|
| 1 | Project Foundation & Infrastructure | ✅ **Complete** | Spring Boot + Next.js + PostgreSQL + Flyway running |
| 2 | Authentication, RBAC & Multi-Tenant Foundation | ✅ **Complete** | Spring Security, JWT, Refresh Token Rotation, Multi-Tenancy, 9 Roles |
| 3 | Venue, Ground, Operating Hours & Pricing Management | ✅ **Complete** | Sports/Amenities catalog, Venues, Grounds, Operating Hours, Integer-Paise Pricing Rules |
| 4 | Inventory & Availability Engine | ✅ **Complete** | Database-backed availability engine, GiST exclusion constraint, slot generation, pricing precedence |
| 5 | Booking Engine & Concurrency | ✅ **Complete** | Hold → Confirm → Cancel state machine, idempotency, GiST concurrency control, expiry scheduler |
| 6 | Customer Marketplace & Discovery | ✅ **Complete** | PostGIS + pg_trgm search, amenity AND filter, availability-aware search, Next.js marketplace UI |
| 7A | Unified Owner Calendar (REST & Maintenance) | ✅ **Complete** | V7 `maintenance_details`, Day/Week/Month calendar API & UI, Maintenance CRUD, Owner Cancel, 14 PG tests |
| 7B | Unified Owner Calendar (WebSocket Sync) | ⏳ Upcoming | Real-time STOMP/WebSocket calendar push updates |
| 8 | Staff POS & Offline Bookings | ⏳ Upcoming | Walk-in flow, phone booking, cash recording |
| 9 | Payments & Financial Reporting | ⏳ Upcoming | Razorpay, webhooks, GST invoices, refunds |
| 10 | Testing & Deployment Hardening | ⏳ Upcoming | Testcontainers, k6 load tests, CI/CD, AWS |

---

## Phase 1 — Project Foundation & Infrastructure

**Status: ✅ Complete**  
**Completed:** 2026-11-22

### Acceptance Criteria
- [x] Spring Boot 3.4 starts on port 8080
- [x] Next.js 14 starts on port 3000
- [x] PostgreSQL 16 runs via Docker Compose / WSL2
- [x] Spring Boot connects to PostgreSQL via HikariCP
- [x] Flyway V1 migration executes successfully
- [x] `GET /api/v1/health` returns `{ "status": "UP", "service": "grydfynd-backend" }`
- [x] Frontend calls backend health endpoint and displays real status
- [x] CORS configured for `localhost:3000`
- [x] Spring Actuator enabled at `/actuator/health`

---

## Phase 2 — Authentication, RBAC & Multi-Tenant Foundation

**Status: ✅ Complete**  
**Completed:** 2026-11-22

### Acceptance Criteria
- [x] Flyway `V2__auth_and_tenants.sql` applied successfully (6 tables: `roles`, `users`, `user_global_roles`, `tenants`, `tenant_memberships`, `refresh_sessions`).
- [x] 9 standard platform & tenant roles seeded.
- [x] BCrypt password hashing implemented with email normalization.
- [x] Stateless Spring Security filter chain with short-lived JWT access tokens (15m TTL).
- [x] Refresh tokens (7d TTL) stored only as SHA-256 hex hashes in PostgreSQL with family reuse detection.
- [x] HttpOnly cookie transport (`SameSite=Lax`, `Path=/api/v1/auth`).
- [x] Multi-tenant facility onboarding (`POST /api/v1/tenants`) and staff invitation/revocation.
- [x] Strict tenant isolation (cross-tenant 403 checks, self-revocation prevented).
- [x] Frontend auth provider with in-memory token, silent cookie refresh, and protected route guards.

---

## Phase 3 — Venue, Ground, Operating Hours & Pricing Management

**Status: ✅ Complete**  
**Completed:** 2026-11-22

### Acceptance Criteria
- [x] Flyway migration `V3__venues_grounds_operating_hours_pricing.sql` applied (7 tables: `sports`, `amenities`, `venues`, `venue_amenities`, `grounds`, `operating_hours`, `pricing_rules`).
- [x] Initial sports catalog seeded (10 sports: Football, Cricket, Badminton, Basketball, Tennis, Volleyball, Swimming, Pickleball, Table Tennis, Squash).
- [x] Initial amenities catalog seeded (12 amenities: Parking, Floodlights, Changing Rooms, Washrooms, Drinking Water, Equipment Rental, First Aid, Showers, Seating Area, Cafeteria, Wi-Fi, Lockers).
- [x] Multi-tenant venue management:
  - Create venue with automatic slug generation (`POST /api/v1/tenants/{tenantId}/venues`).
  - List venues belonging strictly to caller's active tenant (`GET /api/v1/tenants/{tenantId}/venues`).
  - Get venue details (`GET /api/v1/venues/{venueId}`).
  - Update venue details & amenities (`PATCH /api/v1/venues/{venueId}`).
  - Update operational status (`PATCH /api/v1/venues/{venueId}/status` -> `ACTIVE`, `MAINTENANCE`, `INACTIVE`, `DRAFT`).
- [x] Ground / Court management:
  - Create ground under venue (`POST /api/v1/venues/{venueId}/grounds`) with sport, enclosure type (`OUTDOOR`, `INDOOR`, `COVERED`), surface type, and capacity.
  - List grounds for a venue (`GET /api/v1/venues/{venueId}/grounds`).
  - Get ground details (`GET /api/v1/grounds/{groundId}`).
  - Update ground details & capacity (`PATCH /api/v1/grounds/{groundId}`).
  - Update ground operational status (`PATCH /api/v1/grounds/{groundId}/status` -> `ACTIVE`, `MAINTENANCE`, `INACTIVE`).
- [x] Operating Hours schedule:
  - Configurable weekly schedule (`POST /api/v1/venues/{venueId}/operating-hours`).
  - Validates opening time strictly before closing time for open days (`openTime < closeTime`).
  - Rejects overlapping operating windows within the same day.
  - Retrieve venue operating hours (`GET /api/v1/venues/{venueId}/operating-hours`).
- [x] Pricing Rules engine:
  - Integer paise storage and API delivery (`price_paise > 0`), formatted as Rupees in UI.
  - Configurable tiers: `REGULAR`, `PEAK`, `OFF_PEAK`, `WEEKEND`, `SPECIAL`.
  - Day-of-week scoping (All Days or Monday..Sunday).
  - Time window definition (`startTime < endTime`).
  - Deterministic priority weighting.
  - Rejection of negative prices and ambiguous overlapping rules with identical priority.
  - Deactivate pricing rule (`DELETE /api/v1/pricing-rules/{ruleId}`).
- [x] Strict Tenant Authorization:
  - Only authenticated `VENUE_OWNER` or `VENUE_MANAGER` members of a tenant can create/update venues, grounds, schedules, or pricing rules.
  - Cross-tenant reads and writes return `403 Forbidden`.
  - Customers attempting venue/ground modifications return `403 Forbidden`.
- [x] Next.js 14 Frontend Implementation:
  - `/owner/venues` — List of facilities for active tenant with switcher and cards.
  - `/owner/venues/new` — Venue creation form with amenity checkboxes.
  - `/owner/venues/[venueId]` — Venue details, amenities, grounds table, and interactive weekly operating hours schedule editor.
  - `/owner/venues/[venueId]/edit` — Venue edit form.
  - `/owner/venues/[venueId]/grounds/new` — Ground creation form with sport selector.
  - `/owner/grounds/[groundId]` — Ground details, status toggle, pricing rules table, and add pricing rule form with INR-to-paise conversion.
- [x] Full Verification:
  - Clean backend test suite passed 14/14 live test scenarios.
  - Frontend production build succeeded for all 13 routes.

---

## Phase 4 — Inventory & Availability Engine

**Status: ✅ Complete**  
**Completed:** 2026-11-29

### Acceptance Criteria
- [x] Flyway migration `V4__inventory_reservations_and_slot_config.sql` applied:
  - Added `slot_duration_minutes` to `grounds` (default 60, constraint 1–480).
  - Created `inventory_reservations` table (UUID, tenant_id, ground_id, start_time, end_time, reservation_type, reservation_status, notes).
  - PostgreSQL GiST exclusion constraint `excl_no_overlapping_reservations` on `(ground_id, tstzrange(start_time, end_time, '[)'))` for blocking statuses (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`).
- [x] Backend `inventory` module:
  - Enums: `ReservationType`, `ReservationStatus`, `SlotStatus`.
  - Entity: `InventoryReservation` mapped with Hibernate.
  - Repository: `InventoryReservationRepository` with half-open interval overlap query `findBlockingReservations`.
  - Services:
    - `PricingCalculationService`: Deterministic highest-priority pricing rule selection covering slot start time; day-specific rules preferred over wildcard rules.
    - `SlotGenerationService`: Timezone-aware slot generation across venue operating hours, past-time cutoff, GiST-aware reservation overlap detection, and pricing assignment (`AVAILABLE`, `UNAVAILABLE`, `UNPRICED`, `CLOSED`, `PAST`).
    - `AvailabilityService`: Daily availability query + date-range queries (up to 7 days).
  - Controller: `AvailabilityController` exposing `GET /api/v1/grounds/{groundId}/availability` and `GET /api/v1/grounds/{groundId}/availability/range`.
- [x] Spring Security configuration:
  - Public access to availability endpoints for `ACTIVE` venues and grounds.
  - Authenticated owner access permits previewing non-active / draft grounds.
- [x] Frontend Availability UI:
  - Reusable components: `SlotCard`, `AvailabilityGrid`, `AvailabilityLegend`, `DateSelector`.
  - Owner preview page: `/owner/venues/[venueId]/availability` with ground selector, date navigator, and slot states.
  - Customer public preview page: `/venues/[venueId]/availability`.
- [x] End-to-end integration verification:
  - Verified slot generation and pricing precedence (peak ₹1500 overrides regular ₹1000).
  - Verified `UNPRICED` slots for unconfigured windows.
  - Verified 3-day range availability API.
  - Verified PostgreSQL GiST exclusion constraint blocks overlapping reservations at database level.
  - Verified adjacent half-open reservations succeed.
  - Verified active reservations immediately mark slots `UNAVAILABLE`.
  - Frontend production build succeeded for all 15 routes.

---

## Phase 5 — Booking Engine, Reservation Lifecycle & Concurrency Control

**Status: ✅ Complete**  
**Completed:** 2026-11-30

### Acceptance Criteria
- [x] Flyway migration `V5__booking_details_idempotency_audit.sql` applied (`booking_details`, `idempotency_records`, `reservation_audit_events`, partial expiry index `idx_inv_res_held_expires`).
- [x] Backend `booking` module (`com.grydfynd.booking`):
  - `BookingHoldService`: Hold creation with server-authoritative pricing, lazy expiry of stale holds, and PostgreSQL GiST exclusion constraint (`DataIntegrityViolationException` → `SlotUnavailableException` 409).
  - `IdempotencyService`: Persistent SHA-256 request fingerprinting, exact replay on retry, `422 Unprocessable Entity` on key reuse with different payload.
  - `BookingConfirmationService`: Dev-only confirmation (`grydfynd.booking.dev-confirmation-enabled`) with `HELD → CONFIRMED` state machine validation.
  - `BookingCancellationService`: `HELD`/`CONFIRMED → CANCELLED` transition releasing the GiST slot immediately.
  - `ReservationExpiryService` & `ReservationExpiryScheduler`: Periodic batch expiry sweep (15s interval, `@EnableScheduling`).
  - `BookingService` & `BookingController`: `POST /api/v1/bookings/holds`, `POST /api/v1/bookings/{id}/confirm`, `POST /api/v1/bookings/{id}/cancel`, `GET /api/v1/bookings/me`, `GET /api/v1/bookings/{id}`.
- [x] Documentation created/updated (`docs/booking-engine.md`, `docs/architecture.md`, `docs/milestones.md`, `docs/development-log.md`).
- [x] Frontend Next.js 14 integration (`/checkout/[bookingId]`, `/bookings`, `/bookings/[bookingId]`, interactive `SlotCard` hold creation) — production build succeeded across all 19 routes.
- [x] Live integration & concurrency verification passed (5-way parallel race: 1 × `201`, 4 × `409`; idempotency replay & `422` conflict; confirm → `UNAVAILABLE`; cancel → `AVAILABLE`; adjacent half-open slots).

---

## Milestone 7A — Unified Owner Calendar & Maintenance Management

**Status: ✅ Complete**  
**Completed:** 2026-12-01

### Acceptance Criteria
- [x] Flyway migration `V7__calendar_and_maintenance.sql` applied (`maintenance_details` 1:1 with `inventory_reservations`, `idx_maintenance_details_tenant`, `idx_inv_res_tenant_time`).
- [x] Shared authorization & row-locking (`TenantAccessService`, `InventoryReservationRepository.findByIdForUpdate`).
- [x] Maintenance CRUD (`MaintenanceService`, `MaintenanceController`): create, list (including history), edit, and release (`MAINTENANCE → CANCELLED`), preserving PostgreSQL GiST exclusion constraint.
- [x] Owner-initiated booking cancellation (`BookingCancellationService.cancelReservationByTenantActor`) reusing the single cancellation lifecycle.
- [x] Calendar projection & operational summaries (`CalendarController`, `CalendarQueryService`, `CalendarSummaryService`, `CalendarQueryRepository`).
- [x] Next.js `/owner/calendar` UI (Day multi-ground grid, Week view, Month view, Filters, Summary, Details Drawer, Maintenance & Cancellation Modals, 30s visibility-aware REST polling).
- [x] Automated JUnit 5 + PostgreSQL integration suite: 14/14 tests passed (`BUILD SUCCESS`).
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` succeeded across all 23 routes.

---

## Milestone 7B — Real-Time WebSocket Calendar Synchronization

**Status: ✅ Complete**  
**Completed:** 2026-12-01

### Acceptance Criteria
- [x] Spring WebSocket + native STOMP (`/ws`) configured (`WebSocketConfig`, explicit `CORS_ALLOWED_ORIGINS`, `10s` heartbeats, `64 KB` message limit, max `1000` total / `10` per-user sessions).
- [x] Strict WebSocket authentication & topic ACL (`StompAuthenticationInterceptor` validating Bearer JWT + `.requireIssuer(...)` in STOMP `CONNECT`; `StompAuthorizationInterceptor` deny-by-default regex topic ACL + rejecting all client `SEND` frames; `WebSocketSessionRegistry` with `4403` immediate revocation & `5s` `4401`/`4403` expiry/suspension sweep).
- [x] Transactional `AFTER_COMMIT` domain event pipeline (`CalendarChangedEvent`, `CalendarNotificationPublisher`, `CalendarEventListener` with zero JPA entities / zero PII) wired into `BookingHoldService`, `BookingConfirmationService`, `BookingCancellationService`, `ReservationExpiryService`, `MaintenanceService`, `OperatingHoursService`, `GroundService`, `VenueService`, and `TenantService`.
- [x] Frontend `@stomp/stompjs` sync & UI (`useCalendarRealtime`, `stompClient.ts`, `calendarRealtime.ts`, `reconnectPolicy.ts`, `CalendarConnectionStatus`, `AuthProvider.refreshSession()`, `useOwnerCalendar` 350ms/1500ms coalesced refresh + `60s` live / `30s` fallback polling).
- [x] Automated backend JUnit 5 PostgreSQL integration suite: **17/17 tests passed** (`0` failures, `0` errors, `0` skipped — including `WebSocketSecurityAndStompIntegrationTest` and `RealtimeTransactionalEventIntegrationTest`).
- [x] Playwright Chromium multi-session E2E suite (`npm run test:e2e`): **2/2 tests passed** (`0` failed — live customer booking sync, maintenance lifecycle sync, owner cancellation sync, week/month views, offline recovery, and membership revocation).
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` succeeded across all 23 routes (`0` errors).
- [x] Documentation updated (`docs/realtime-calendar.md`, `architecture.md`, `milestones.md`, `development-log.md`, `roadmap-alignment.md`, `feature-traceability-matrix.md`, `architecture-decisions.md`, `unified-calendar.md`).

---

## Milestone 8 — Staff POS, Guest Customers & Multi-Channel Booking Management

**Status: ✅ Complete**  
**Completed:** 2026-12-01

### Acceptance Criteria
- [x] Flyway migration `V8__assisted_bookings_and_guest_customers.sql` applied on `grydfynd` & `grydfynd_test` (`booking_details.customer_id` nullable with name/phone/email snapshots, `created_by_user_id`, external platform metadata + `uq_booking_external_ref_tenant`, `payment_records`, `staff_ground_assignments`, `tenant_memberships.can_collect_offline_payments`).
- [x] Shared inventory acquisition core (`ReservationAcquisitionService`) reused by `BookingHoldService` (`HELD`) and `AssistedBookingService` (`CONFIRMED` across `WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`), preserving PostgreSQL `excl_no_overlapping_reservations` (mapping `23P01` & `40P01` to HTTP `409`) and `WALK_IN` current-slot 15-min remaining grace.
- [x] Staff RBAC & privacy (`TenantAccessService` ground assignments + explicit payment collection permission; rate-limited exact customer lookup; guest bookings excluded from unrelated customer `/bookings/me`; `GROUND_STAFF` summary financial redaction).
- [x] Offline payment recording (`OfflinePaymentService`, `OfflinePaymentController`, `PaymentRecord`, `BookingPaymentStatus`: `UNPAID`/`PARTIALLY_PAID`/`PAID`, strict `inventory_reservations -> booking_details` `FOR UPDATE` lock order, persistent idempotency, paid-booking cancellation guard).
- [x] Real-time & calendar integration (`BOOKING_CREATED` + `PAYMENT_RECORDED` `AFTER_COMMIT` events with zero PII; `CalendarQueryRepository` guest & payment projections; `AssistedBookingModal` via `CalendarToolbar` `+ Create Booking`).
- [x] Staff POS Next.js UI (`/staff/dashboard`, `/staff/pos`, `/staff/bookings`, `/staff/bookings/[bookingId]`, `/staff/calendar`, `BookingReceipt` printable acknowledgement, `PosDailySummary`, `409` conflict input preservation & network retry idempotency).
- [x] Automated backend JUnit 5 + PostgreSQL integration & concurrency suite: **21/21 tests passed** (`0` failures, `0` errors, `0` skipped — including 20-thread mixed-channel concurrency & 5-thread concurrent payment collection).
- [x] Playwright Chromium multi-session E2E suite (`npm run test:e2e`): **3/3 tests passed** (`0` failed).
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` succeeded across all 27 routes (`0` errors).
- [x] Documentation created/updated (`docs/staff-pos.md`, `docs/offline-payment-recording.md`, plus `architecture.md`, `milestones.md`, `development-log.md`, `roadmap-alignment.md`, `feature-traceability-matrix.md`, `architecture-decisions.md`, `booking-engine.md`, `unified-calendar.md`, `realtime-calendar.md`).

---

## Milestone 9A: Payment Foundation & Razorpay Integration — DONE (2026-12-01)

**Completed:** 2026-12-01 (WireMock, PostgreSQL concurrency, and simulated browser E2E verified; Live Razorpay sandbox **BLOCKED — CREDENTIALS REQUIRED**)

### Acceptance Criteria
- [x] Flyway migration `V9__payment_foundation.sql` applied on `grydfynd` & `grydfynd_test` (`payment_attempts`, `webhook_events`, `payment_compensations`, `tenant_billing_configs`, bounded `PAYMENT_PENDING` deadlines on `inventory_reservations`, non-blocking `payment_outcome` on `booking_details`, compatible `payment_records` extension preserving historical `STAFF_RECORDED` entries).
- [x] Gateway abstraction (`PaymentGateway`, `PaymentGatewayRegistry`, `RazorpayPaymentGateway`, constant-time `HmacSignatureVerifier`) with `PAYMENT_GATEWAY_ENABLED=false` & `PAYMENT_SIMULATED_ENABLED=false` safe defaults and startup credential/profile guardrails.
- [x] Isolated dev/test simulator (`SimulatedPaymentGateway`, `SimulatedGatewayController` `@Profile({"dev","test"})`) flagging simulated records cleanly as `SIMULATED_DEV`, forbidden under production profiles.
- [x] Two-phase non-locking order creation (`PaymentOrderService`), checkout signature & authoritative API verification (`PaymentVerificationService`), persistent HMAC webhook inbox (`WebhookProcessingService`), and shared canonical-lock orchestration (`PaymentOrchestrationService`: `inventory_reservations -> booking_details -> payment_attempts`).
- [x] Bounded `ReservationExpiryService` (10m hold + max 5m extension = 15m cap, gateway checks strictly outside DB locks) + `PaymentRecoveryScheduler` (startup & scheduled webhook/ambiguous-attempt recovery).
- [x] Late/duplicate/overpayment protection: preserves `EXPIRED`/`CANCELLED` (no automatic inventory re-acquisition even when slot remains free) and persists durable `payment_compensations` for M9B refund processing.
- [x] Checkout UI (`/checkout/[bookingId]`) supporting Razorpay Hosted Checkout, labeled dev simulated checkout, page-reload attempt recovery, background status polling, disabled-gateway UI, and late-payment compensation notice.
- [x] Automated backend JUnit 5 + PostgreSQL + WireMock suite: **32/32 tests passed** (`0` failures, `0` errors, `0` skipped — 21 M8 regression + 11 M9A tests).
- [x] Playwright Chromium E2E suite: **5/5 tests passed** across Pass A (simulated checkout 5-scenario flow, `realtime-calendar`, `staff-pos`) & Pass B (`disabled-gateway.spec.ts`).
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` passed after final edit.
- [x] Documentation created/updated (`payment-architecture.md`, `razorpay-integration.md`, `payment-state-machine.md`, `architecture-decisions.md`, `feature-traceability-matrix.md`, `roadmap-alignment.md`, `milestones.md`, `development-log.md`, `.env.example`).

---

## Milestone 9B — Refunds, Payment Reconciliation & Financial Recovery *(Completed & Verified)*

- [x] Schema migration (`V10__refunds_and_payment_reconciliation.sql`): added `cancellation_policies`, `refunds`, `refund_audit_events`, `payment_corrections`, `reconciliation_cases`, and `reconciliation_work_items`, plus partial uniqueness (`uq_refunds_compensation WHERE compensation_id IS NOT NULL AND refund_status <> 'FAILED'`) and claim/query indexes verified via PostgreSQL `EXPLAIN`.
- [x] Configurable versioned cancellation policies (`CancellationPolicyService`, `CancellationPolicyController`) with two-sided time-to-kickoff evaluation, venue-forced 100% refunds, and immutable policy snapshots on cancellation.
- [x] Gateway & simulated refund adapters (`RazorpayPaymentGateway`, `SimulatedPaymentGateway`, `SimulatedGatewayController` behind `@Profile({"dev","test"})`) gated by `grydfynd.payment.production-refund-enabled=false` by default; offline Cash/UPI refund recording and settlement (`OfflineRefundService`); immutable payment corrections (`PaymentCorrectionService`, preserving original amount).
- [x] Shared refund state machine and orchestration (`RefundEligibilityService`, `RefundStateService`, `RefundOrchestrationService`), unlocking paid booking cancellations cleanly across online (`/api/v1/bookings/{id}/cancel`), calendar (`/api/v1/tenants/{tenantId}/calendar/events/{reservationId}/cancel`), and POS (`/api/v1/tenants/{tenantId}/pos/bookings/{id}/cancel`).
- [x] Refund webhook processing (`refund.created`, `refund.processed`, `refund.failed`) with HMAC-SHA256 verification and automatic dead-letter case escalation (`WebhookProcessingService`).
- [x] Durable PostgreSQL `FOR UPDATE SKIP LOCKED` lease worker, exponential retry policy, metrics contributor (`/actuator/info` `reconciliation`), compensation auto-execution (`No Auto Re-acquisition` enforced), and manual review case workflow (`ReconciliationClaimService`, `ReconciliationWorker`, `ReconciliationQueueService`, `PaymentCompensationService`, `ReconciliationMetricsService`, `ReconciliationController`).
- [x] Frontend UI: `CancellationDialog`, `OwnerCancellationDialog`, `RefundStatusTimeline`, `/owner/refunds`, `/owner/refunds/[refundId]`, `/admin/finance/reconciliation`, POS booking correction/refund modals, and public `/venues/[venueId]/availability` discovery fix.
- [x] Automated backend JUnit 5 + PostgreSQL + WireMock suite (`mvn clean test package`): **41/41 tests passed** (`0` failures, `0` errors, `0` skipped — 32 regression + 9 M9B tests).
- [x] Playwright Chromium E2E suite: **6/6 tests passed** across Pass A (**5/5**: `m9b-refunds-reconciliation`, `payment-checkout`, `realtime-calendar` unit + E2E, `staff-pos`) and Pass B (**1/1**: `disabled-gateway`). Live Razorpay sandbox refund API remains `BLOCKED — CREDENTIALS REQUIRED`.
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` passed across **30 routes**.
- [x] Documentation created/updated (`refund-architecture.md`, `refund-state-machine.md`, `cancellation-policy-engine.md`, `reconciliation-engine.md`, `payment-corrections-and-offline-refunds.md`, `architecture.md`, `architecture-decisions.md`, `booking-engine.md`, `payment-architecture.md`, `payment-state-machine.md`, `razorpay-integration.md`, `milestones.md`, `development-log.md`, `roadmap-alignment.md`, `feature-traceability-matrix.md`, `.env.example`).

---

### Milestone 9C: Double-Entry Financial Ledger, Commission, Settlement Accruals & Financial Documents
Status: COMPLETE & VERIFIED (Simulated / WireMock; Live Razorpay Sandbox BLOCKED — Credentials Required)
Duration: Verified after M9B
Dependencies: M9A, M9B

#### Deliverables
- [x] Flyway migrations `V11__financial_ledger_and_posting.sql`, `V12__commission_and_settlement_accruals.sql`, and `V13__financial_documents.sql` with PostgreSQL double-entry invariant triggers (`enforce_ledger_transaction_balance`, `enforce_ledger_entry_immutability`, `enforce_ledger_account_protection`), append-only posting items, commission policy snapshots, settlement accrual/batch tables, and per-tenant document sequence counters.
- [x] Append-only double-entry ledger core (`AccountingBook`, `LedgerAccount`, `LedgerTransaction`, `LedgerEntry`, `LedgerPostingEngine`, `LedgerAccountService`, `TrialBalanceService`) separating `CUSTOMER_PAYMENT`, `PAYMENT_SETTLEMENT_ACCRUAL`, `REFUND_ACCRUAL`, `CORRECTION_ADJUSTMENT`, `LATE_CAPTURE_UNALLOCATED`, `UNALLOCATED_COMPENSATION_REFUND`, `SETTLEMENT_BATCH_PREPARED`, `SETTLEMENT_BATCH_CANCELLED`, and `REVERSAL` transactions.
- [x] Transactional `AFTER_COMMIT` (`PROPAGATION_REQUIRES_NEW`) financial posting & backfill pipeline (`FinancialPostingService`, `FinancialEventProcessor`, `FinancialPostingWorker`, `HistoricalBackfillService`) with safe dry-run/execute backfill that never fabricates unconfigured historical commissions.
- [x] Commercial-isolation commission & accrual engine (`CommissionPolicyService`, `CommissionCalculationService`, `SettlementAccrualService`, `SettlementBatchService`, `OwnerFinancialBalanceService`): defaults keep `production-commission-enabled=false`, `tax-invoicing-enabled=false`, and `payout-execution-enabled=false` (batches stop at `APPROVED` pending M9D payout execution).
- [x] Sequential non-tax PDF document engine (`DocumentNumberService`, `DocumentGenerationService`, `DocumentGenerationWorker`, `PdfGenerationService` using Apache PDFBox, `LocalDocumentStorageService`): `PAYMENT_RECEIPT`, `REFUND_RECEIPT`, `SETTLEMENT_STATEMENT`, plus GST `TAX_INVOICE` / `CREDIT_NOTE` explicitly gated (`TAX_INVOICING_DISABLED`) until GST compliance is enabled, and retryable failed document jobs preserving the pre-allocated `documentNumber`.
- [x] Accounting integrity & reconciliation checks (`AccountingReconciliationService`, `TenantFinanceController`, `FinancialAdminController`, `BookingDocumentController`, `/actuator/info` `financialLedger` contributor).
- [x] Frontend M9C workspaces (`BookingDocumentsPanel`, `/owner/finance/summary`, `/owner/finance/settlements`, `/owner/finance/documents`, `/admin/finance/ledger`, `/admin/finance/trial-balance`, `/admin/finance/posting-review`) and `Header` RBAC links.
- [x] Backend JUnit 5 + PostgreSQL + WireMock suite: **49/49 tests passed** (`FinancialLedgerAndTriggerIntegrityTest`, `FinancialAccountingAndCommissionIntegrationTest`, `SettlementAndDocumentIntegrationTest`, plus full M1–M9B regression suite).
- [x] Playwright Chromium E2E suite: **7/7 tests passed** across Pass A (**6/6**: `m9b-refunds-reconciliation`, `m9c-ledger-commission-documents`, `payment-checkout`, `realtime-calendar` unit + E2E, `staff-pos`) and Pass B (**1/1**: `disabled-gateway`). Live Razorpay sandbox remains `BLOCKED — CREDENTIALS REQUIRED`.
- [x] Frontend `tsc --noEmit`, `next lint`, and `next build` passed across **36 routes** (27 static pages / 36 total app routes).
- [x] Documentation created/updated (`financial-ledger.md`, `chart-of-accounts.md`, `accounting-posting-rules.md`, `commission-engine.md`, `settlement-accruals.md`, `financial-documents.md`, `accounting-reconciliation.md`, `financial-data-backfill.md`, `architecture.md`, `architecture-decisions.md` (`ADR-13`), `payment-architecture.md`, `refund-architecture.md`, `milestones.md`, `development-log.md`, `roadmap-alignment.md`, `feature-traceability-matrix.md`, `.env.example`).
