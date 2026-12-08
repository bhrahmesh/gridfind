# GrydFynd — Architecture Decision Record (Audit & Deviations)

> **Audit Date:** 2026-11-30  
> **Purpose:** Document architectural choices made in Milestones 1–6 that diverge from or refine [PLAN.md](../PLAN.md), record technical debt, and surface decisions requiring stakeholder approval before Milestone 7.

---

## ADR-01: Unified `inventory_reservations` Table vs. Separate Holds/Bookings/Maintenance Tables

- **PLAN.md Specification:** Separate `booking_holds`, `bookings`, and `maintenance_blocks` tables, each with its own GiST exclusion constraint.
- **Actual Implementation:** Single authoritative `inventory_reservations` table (`V4`) with `reservation_status` (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`, `CANCELLED`, `EXPIRED`) and a single partial GiST exclusion constraint `excl_no_overlapping_reservations`, paired 1:1 with `booking_details` (`V5`) for customer/booking metadata.
- **Rationale:** Prevents cross-table race conditions (e.g., a hold overlapping a maintenance block or confirmed booking) at the PostgreSQL level with one atomic constraint.
- **Impact on Future Milestones:** **Positive.** M7 (Maintenance blocks), M8 (Walk-in POS), and M9 (Payments) all write to `inventory_reservations`.
- **Action Required:** None — preserve this design.

---

## ADR-02: Deferred Redis & RabbitMQ Infrastructure

- **PLAN.md Specification:** 3-layer concurrency defense (Redis `SETNX` + `SELECT FOR UPDATE` + GiST exclusion), Redis slot availability cache, and RabbitMQ + `outbox_events` for async notifications/invoices.
- **Actual Implementation:** PostgreSQL-only concurrency (GiST exclusion constraint + Hibernate/Spring `@Transactional`), no Redis, no RabbitMQ, no `docker-compose.yml` services active (PostgreSQL 16 runs in WSL2 Ubuntu).
- **Rationale:** Avoids premature distributed-system complexity during early milestones while proving the mathematical correctness of the PostgreSQL invariant first (aligns with `PLAN.md` Principle #4: Graceful Degradation).
- **Impact on Future Milestones:**
  - M7–M8 can proceed without Redis/RabbitMQ.
  - M9 (Payments/Invoices) and M10 (500-VU load tests) will need `outbox_events` (and optionally Redis slot caching + RabbitMQ) to meet `<300ms p95` availability and async PDF invoice SLAs.

---

## ADR-03: Authentication & JWT Signing Deviations

- **PLAN.md Specification:** RS256 asymmetric JWTs with private key in AWS Secrets Manager; MSG91 OTP login; Google OAuth 2.0; `TenantContext` ThreadLocal; `SameSite=Strict` cookies.
- **Actual Implementation:**
  - `JwtService.java` uses **HS256** symmetric HMAC-SHA256 with a hardcoded dev fallback secret (`@Value("${grydfynd.security.jwt.secret:default-secret-...}")`).
  - Refresh token uses `HttpOnly`, `SameSite=Lax`, `Path=/api/v1/auth` cookie.
  - Authorization checks use explicit `@AuthenticationPrincipal UserPrincipal` + `TenantMembership` queries rather than a ThreadLocal `TenantContext`.
  - Only email + password registration/login is implemented; OTP and Google OAuth are unimplemented.
- **Technical Debt / Risk:** Hardcoded fallback JWT secret must be removed/rejected in non-dev profiles before staging/production (M10).

---

## ADR-04: Venue, Ground, Operating Hours & Pricing Refinements

- **PLAN.md Specification:** `ground_sports` M:N table; boolean amenity columns on `venues`; `operating_hours` scoped strictly to `ground_id` with `day_of_week 0..6`.
- **Actual Implementation (`V3`, `V4`):**
  - `grounds.sport_id` is a direct `NOT NULL` FK to `sports` (1 sport per ground).
  - Normalized `amenities` + `venue_amenities` M:N join table.
  - `operating_hours` has `venue_id NOT NULL` + nullable `ground_id` and ISO-8601 `day_of_week 1..7`.
  - `pricing_rules` uses `price_paise INTEGER` and `priority INTEGER` with overlap-at-same-priority validation.
- **Impact:** Cleaner and more extensible than `PLAN.md` SQL. No schema rollback needed.

---

## ADR-05: Booking Details `customer_id` Constraint (Blocker for M7/M8 if Unaddressed)

- **Actual Implementation (`V5`):** `booking_details.customer_id UUID NOT NULL REFERENCES users(id)`.
- **Issue for M7 / M8:**
  - **M7 (Maintenance Blocks):** Maintenance blocks do not have a customer; they should be written directly to `inventory_reservations` (`reservation_type = 'MAINTENANCE'`, `reservation_status = 'MAINTENANCE'`) without creating a `booking_details` row.
  - **M8 (Staff POS Walk-in / Phone):** Walk-in customers frequently do not have an existing `users` account. `NOT NULL` on `customer_id` will block walk-in booking creation unless addressed.
- **Decision Required (Before M8):** Either make `booking_details.customer_id` nullable and add `customer_name`/`customer_phone` columns in `V7`/`V8`, OR auto-provision shadow guest `users` records by phone number.

---

## ADR-06: Milestone 6 Discovery Architecture & Approved Deferrals

- **PLAN.md Specification:** `marketplace` / `VenueSearchService`, SSR `/venues/{city}/{sport}/{slug}`, Google Maps view, booking-verified reviews, favourites.
- **Actual Implementation (Completed & Verified in M6):**
  - `com.grydfynd.discovery` (`DiscoveryController`, `DiscoveryService`, `VenueDiscoveryRepository` via `NamedParameterJdbcTemplate` + PostGIS + `pg_trgm`).
  - `V6__marketplace_discovery.sql` applied on `grydfynd` and `grydfynd_test`.
  - Amenity filtering uses **AND semantics** (venue must possess all selected `amenityIds`).
  - Availability-aware discovery (`date`, `startTime`, `endTime`) uses set-based batch queries across `OperatingHoursRepository`, `PricingRuleRepository`, and `InventoryReservationRepository`, delegating pricing resolution to `PricingCalculationService` before pagination.
  - `VenueService.createVenue` and `updateVenue` synchronize `venues.location` (`GEOGRAPHY(POINT, 4326)`) via `VenueRepository.syncLocation` (`ST_MakePoint(lng, lat)`).
  - **Approved Deferral:** Dedicated SEO SSR slug routes `/venues/{city}/{sport}/{slug}` are deferred to a future SEO milestone; existing `/venues/[venueId]` route is preserved.

---

## ADR-07: Technical Debt Register

| # | Item | Severity | Location | Status / Target Milestone |
|---|---|---|---|---|
| 1 | `VenueDiscoveryRepository.java` compilation error + unapplied `V6` | **Resolved** | `discovery/repository/VenueDiscoveryRepository.java`, `V6` | **Resolved in M6** |
| 2 | Zero unit/integration tests beyond `contextLoads()` | **Resolved (Baseline)** | `backend/src/test/java/` (`grydfynd_test`) | **8/8 PostgreSQL tests passing (M6)**; expand in M7+ & M10 |
| 3 | Cross-user booking access returns `401` instead of `403` | **Medium** | `BookingConfirmationService`, `BookingService`, `GlobalExceptionHandler` | **M7 / M10** |
| 4 | `ReservationExpiryService` does not check `PAYMENT_PENDING` | **High (for M9)** | `booking/service/ReservationExpiryService.java` | **M9** |
| 5 | Hardcoded HS256 JWT fallback secret | **High (for Prod)** | `auth/security/JwtService.java` | **M10** |
| 6 | No `MaintenanceBlockService` / controller for `MAINTENANCE` rows | **Resolved (M7A)** | `inventory/service/MaintenanceService.java`, `V7` | **Resolved in M7A** |
| 7 | `BookingSource` missing `WHATSAPP`, `EXTERNAL_MANUAL` | **Resolved (M8)** | `booking/enums/BookingSource.java`, `V8` | **Resolved in M8** (`WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`) |

---

## ADR-08: Milestone 7A Unified Calendar & Maintenance Decisions (2026-12-01)

1. **Supplementary `maintenance_details` Table (`V7`):** Rather than altering `inventory_reservations` with maintenance-only nullable columns or creating a separate `maintenance_blocks` interval table, `maintenance_details` stores maintenance metadata (`reason`, `notes`, `created_by`, `updated_by`, `released_at`, `released_by`, `release_reason`) 1:1 with `inventory_reservations`, preserving `excl_no_overlapping_reservations` as the single mathematical overlap authority.
2. **Release Semantics (`MAINTENANCE → CANCELLED`):** Releasing a maintenance block transitions `reservation_status` to `CANCELLED` (excluded from the GiST partial index) rather than deleting rows, preserving historical maintenance and audit history.
3. **Pessimistic Row Locking on State Mutations:** Added `InventoryReservationRepository.findByIdForUpdate` (`PESSIMISTIC_WRITE`) for `BookingConfirmationService`, `BookingCancellationService`, and `MaintenanceService` updates/releases so concurrent confirmation vs cancellation and concurrent edits serialize safely.
4. **Calendar Library Selection:** Chose a lightweight custom Tailwind + React resource calendar (`CalendarDayView`, `CalendarWeekView`, `CalendarMonthView`) using `Intl.DateTimeFormat` against `venueTimezone` instead of FullCalendar Premium (`resourceTimeGrid` requires commercial licensing) or `react-big-calendar`. See [unified-calendar.md](unified-calendar.md).

---

## ADR-09: Milestone 7B Real-Time WebSocket & STOMP Calendar Synchronization (2026-12-01)

1. **WebSocket Strictly Invalidation-Only (`Calendar is King`):** All booking holds, confirmations, cancellations, expirations, and maintenance CRUD remain synchronous REST operations backed by PostgreSQL `inventory_reservations` and `excl_no_overlapping_reservations`. Client-initiated STOMP `SEND` frames are unconditionally rejected (`AccessDeniedException`).
2. **Native WebSocket Endpoint (`/ws`) without SockJS:** Modern browsers and native clients connect via `/ws` (`WebSocketConfig.java`) with explicit `CORS_ALLOWED_ORIGINS` validation (`OriginHandshakeInterceptor`). `/ws` permits HTTP upgrade while STOMP `CONNECT` strictly validates `Authorization: Bearer <accessToken>` (keeping JWTs out of URL query strings and server access logs) via `JwtService.extractClaims` (including `.requireIssuer(issuer)`).
3. **`AFTER_COMMIT` Domain Event Bridge:** Services publish immutable `CalendarChangedEvent` domain events containing zero JPA entities or customer PII. `CalendarEventListener` (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`) relays only committed mutations to `/topic/tenants/{tenantId}/venues/{venueId}/calendar`; broker failures are caught inside `CalendarNotificationPublisher` so PostgreSQL state never rolls back.
4. **Session Eviction on Membership Revocation & Expiry:** `WebSocketSessionRegistry` tracks active sessions, closes immediately with `4403` on `TenantMembershipRevokedEvent`, and sweeps expired JWTs (`4401`) or suspended/revoked memberships (`4403`) every `5s`.
5. **Single-Instance Broker Tradeoff:** Spring's in-memory `SimpleBroker` provides best-effort delivery within one backend instance; multi-instance fan-out (Redis Pub/Sub or RabbitMQ STOMP relay + transactional `outbox_events`) remains deferred (`ADR-02`). Client reconciliation via REST on reconnect, visibility resume, and `60s`/`30s` polling recovers any missed events. See [realtime-calendar.md](realtime-calendar.md).

---

## ADR-10: Milestone 8 Staff POS, Guest Customers & Offline Payments (2026-12-01)

1. **Shared Reservation Acquisition (`ReservationAcquisitionService`):** Online holds (`HELD`) and all assisted POS bookings (`WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL` acquiring `CONFIRMED` directly) converge on `ReservationAcquisitionService` writing exclusively to `inventory_reservations` with PostgreSQL `excl_no_overlapping_reservations`. Both `23P01` (`DataIntegrityViolationException`) and concurrent GiST insert contention (`ConcurrencyFailureException` / `40P01`) map deterministically to HTTP `409 Conflict`.
2. **Nullable `customer_id` Guest Snapshots (`V8`):** `booking_details.customer_id` is nullable; guest bookings store `customer_name`, `customer_phone`, and optional `customer_email` snapshots plus separate `created_by_user_id` without creating shadow `users` accounts or implicitly linking accounts by phone match.
3. **Scoped Staff RBAC & Offline Payment Permissions:** `GROUND_STAFF` access is optionally restricted via `staff_ground_assignments`, cannot create `OWNER_CREATED` bookings or cancel reservations, sees redacted daily summaries (`financialsVisible = false`), and cannot record offline payments unless `tenant_memberships.can_collect_offline_payments = true`.
4. **Immutable `payment_records` & Consistent Lock Order:** All state-changing booking and payment paths lock `inventory_reservations` (`FOR UPDATE`) before `booking_details` (`FOR UPDATE`) to prevent deadlocks and over-collection across concurrent requests. Cancellation of bookings with `collectedPaise > 0` is cleanly rejected (`409`) until Milestone 9 introduces refunds and reversals. See [staff-pos.md](staff-pos.md) and [offline-payment-recording.md](offline-payment-recording.md).

---

## 8. Approved Architectural Decisions (2026-11-30)

1. **Milestone 6 Gate:** Completed and verified before Milestone 7.
2. **Walk-in Customer Modeling (for M8):** Approved making `booking_details.customer_id` nullable with `customer_name`/`customer_phone` snapshots (deferred to **Milestone 8**).
3. **Milestone 7 Split:** **M7A** (REST calendar + maintenance block operations) followed by **M7B** (WebSocket real-time synchronization).
4. **Automated Testing Standard:** JUnit 5 + real PostgreSQL integration testing (`grydfynd_test`) is mandatory from Milestone 6 onward.
5. **Deferred Infrastructure:** Redis, RabbitMQ, and transactional outbox remain deferred and tracked in the roadmap.

---

## ADR-11: Milestone 9A Payment Foundation & Razorpay Integration (2026-12-01)

1. **Preserve & Extend `payment_records` (`V9`):** Extended M8 `payment_records` compatibly rather than creating a competing `payments` table. Historical `CASH`/`UPI_OFFLINE` entries retain `STAFF_RECORDED`, Razorpay-verified payments use `GATEWAY_VERIFIED`, and isolated dev/test browser simulation uses `SIMULATED_DEV` (never impersonating `GATEWAY_VERIFIED`).
2. **Two-Phase Gateway Calls Outside PostgreSQL Locks:** `PaymentOrderService`, `PaymentVerificationService`, `WebhookProcessingService`, `ReservationExpiryService`, and `PaymentRecoveryScheduler` never hold database locks while issuing Razorpay HTTP requests. State transitions lock in canonical order (`inventory_reservations -> booking_details -> payment_attempts`).
3. **Bounded `PAYMENT_PENDING` Deadlines:** Holds (`10m` default) enter blocking `PAYMENT_PENDING` during checkout with extensions capped at `+5m` beyond `original_expires_at` (`15m` total maximum blocking duration). Unresponsive gateways do not extend inventory indefinitely; expired attempts remain preserved in `payment_attempts` for scheduler recovery.
4. **No Automatic Late-Payment Re-Acquisition:** Rejected automatic re-acquisition after `EXPIRED`/`CANCELLED` even when the slot remains free. Late captures preserve `EXPIRED`/`CANCELLED`, store the `payment_record`, set non-blocking `booking_details.payment_outcome = CONFLICT_REFUND_REQUIRED`, and insert durable `payment_compensations` for M9B refund processing.
5. **Disabled-by-Default Gateway & Safe Test Simulation:** `PAYMENT_GATEWAY_ENABLED=false` and `PAYMENT_SIMULATED_ENABLED=false` by default; production profiles reject simulated mode at startup. Production commercial billing (`ledger`, `commission_bps`, GST invoices, Razorpay Route settlements) remains isolated/deferred to M9B–M9D until commercial approval. See [payment-architecture.md](payment-architecture.md), [razorpay-integration.md](razorpay-integration.md), and [payment-state-machine.md](payment-state-machine.md).

---

## ADR-12: Milestone 9B Refunds, Policy Engine, Reconciliation & Financial Recovery (2026-12-03)

1. **Additive V10 Schema Extending `payment_records` & `payment_compensations` (`V10`):** Introduced `cancellation_policies`, `booking_cancellation_policy_snapshots`, `payment_corrections`, `refund_request_groups`, `refunds`, `refund_audit_events`, `reconciliation_work`, and `reconciliation_cases` without altering `V1`–`V9` migrations or inventory GiST constraints.
2. **Immutable Acquisition-Time Policy Snapshots & Historical Fallback:** Bookings capture `booking_cancellation_policy_snapshots` on acquisition so future policy edits never retroactively modify existing customer entitlements; pre-`V10` historical bookings resolve cleanly via a transient `legacyFallback=true` default schedule (`>=48h` 100%, `24h–48h` 50%, `<24h` 0%, venue-forced 100%, `COLLECTED_PERCENT`, `GATEWAY_FIRST_MOST_RECENT`, integer paise floor division).
3. **Production Refund Safeguard Until Commercial Approval:** `PAYMENT_PRODUCTION_REFUND_ENABLED=false` prevents real Razorpay refund execution under production profiles pending commercial approval, while WireMock and isolated dev/test `SIMULATED_DEV` modes verify full Razorpay Refunds API contracts, webhooks, timeouts, retries, and compensation resolution.
4. **Canonical Global Lock Order & Non-Blocking Network Dispatch:** All concurrent refund, correction, compensation, and cancellation mutations acquire locks strictly in `inventory_reservations -> booking_details -> payment_attempts (id ASC) -> payment_records (id ASC) -> refunds / refund_request_groups -> payment_compensations -> reconciliation_work / reconciliation_cases`. All Razorpay HTTP calls run strictly outside DB transactions via Claim -> Gateway Call -> Finalize phases.
5. **Fenced Lease Workers (`FOR UPDATE SKIP LOCKED`) & Durable Manual Review:** Reconciliation work executes across worker cycles with `claim_token` fencing and automatic stale-lease reclamation; exhausted retries (`maxAttempts=10`, exponential backoff + jitter) and non-retryable 4xx gateway failures move cleanly to `MANUAL_REVIEW` + `ReconciliationCase`. Double-entry ledger, commissions, GST tax documents, and payouts remain isolated to **M9C/M9D**. See [refund-architecture.md](refund-architecture.md), [refund-state-machine.md](refund-state-machine.md), [cancellation-policy-engine.md](cancellation-policy-engine.md), [reconciliation-engine.md](reconciliation-engine.md), and [payment-corrections-and-offline-refunds.md](payment-corrections-and-offline-refunds.md).

---

## ADR-13: Milestone 9C Double-Entry Ledger, Commission Engine, Settlements & Financial Documents (2026-12-04)

1. **PostgreSQL Trigger-Enforced Immutability & Deferred Double-Entry Balance (`V11`):** Every `POSTED` ledger transaction is enforced at `COMMIT` via `DEFERRABLE INITIALLY DEFERRED` constraint trigger `trg_ledger_tx_balanced` (>= 2 entries, both DEBIT & CREDIT present, `SUM(DEBIT) == SUM(CREDIT)`), book/tenant/currency boundary triggers, and append-only `UPDATE`/`DELETE` guards (`fn_prevent_posted_entry_mutation`, `fn_prevent_posted_tx_mutation`). Corrections always append reversing transactions.
2. **Post-Commit `PROPAGATION_REQUIRES_NEW` Outbox Processing (`FinancialPostingWorker` & `DocumentGenerationWorker`):** Operational services enqueue `financial_posting_events` and `financial_document_jobs` atomically inside the operational DB commit, while `@TransactionalEventListener(phase = AFTER_COMMIT)` executes via `TransactionDefinition.PROPAGATION_REQUIRES_NEW` so immediate generation runs in a fresh Hibernate transaction without rolling back slot/payment state.
3. **Strict Commercial Isolation (`production-commission-enabled=false`, `tax-invoicing-enabled=false`, `payout-execution-enabled=false`):** Seeded 300 bps fixture (`PLATFORM_ILLUSTRATIVE_DEFAULT`) is flagged `is_test_fixture=TRUE` and restricted to `dev`/`test`; statutory GST invoices reject requests until commercial configuration approval; settlement batch workflows stop cleanly at `APPROVED` without triggering external bank/Route payouts.
4. **Offline & Late-Capture Financial Boundaries:** Owner-held `STAFF_RECORDED` cash/UPI payments post `NOOP` unless an `ALL_SOURCES`/`OFFLINE_ONLY` commission policy applies (creating `OWNER_COMMISSION_RECEIVABLE`, never `OWNER_PAYABLE` or settlement accruals). Late captures hold funds strictly in `CUSTOMER_UNALLOCATED_FUNDS` with zero commission and zero inventory resurrection.
5. **Global Unique Sequential Document Codes & Multi-Tenant Discrimination (`V13`):** `DocumentNumberService` combines a normalized business prefix with a 6-character tenant UUID hash (`GF-<PREFIX><UID6>-<TYPE>-<YEAR>-<SEQ>`) incremented via PostgreSQL atomic `INSERT ... ON CONFLICT DO UPDATE`, preserving failed numbers across manual retries and rendering non-tax A4 PDFs with Apache PDFBox 3. See [financial-ledger.md](financial-ledger.md), [accounting-posting-rules.md](accounting-posting-rules.md), [chart-of-accounts.md](chart-of-accounts.md), [commission-engine.md](commission-engine.md), [settlement-accruals.md](settlement-accruals.md), [financial-documents.md](financial-documents.md), [accounting-reconciliation.md](accounting-reconciliation.md), and [financial-data-backfill.md](financial-data-backfill.md).
