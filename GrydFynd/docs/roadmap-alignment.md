# GrydFynd — Roadmap Alignment & Architecture Audit

> **Audit Date:** 2026-11-30  
> **Scope:** Full audit of current implementation (`backend/`, `frontend/`, Flyway `V1`–`V6`, `docs/`) against master [PLAN.md](../PLAN.md) before starting Milestone 7 (Unified Owner Calendar).  
> **Code Changes Made During Audit:** None (read-only audit per instructions).

---

## 1. Executive Verdict: Readiness for Milestone 7A

**Conclusion: READY to begin Milestone 7A — Unified Owner Calendar (REST + Maintenance Operations).**

Milestone 6 (Customer Marketplace & Discovery Engine) has been recovered, completed, migrated (`V6`), compiled, and verified end-to-end:

1. **Backend compilation & packaging:** `VenueDiscoveryRepository.java` text-block and PostgreSQL typed-null binding issues resolved; `mvn package` succeeds cleanly.
2. **Flyway V6 applied:** `flyway_schema_history` in both `grydfynd` (dev) and `grydfynd_test` (test) confirms `V1`–`V6` applied with `success = t` (PostGIS + `pg_trgm` active).
3. **Milestone 6 functionality complete:** Text search, city/sport/price filters, `amenityIds` (AND semantics), PostGIS proximity (`ST_DWithin`/`ST_Distance`) & `VenueService` location sync, and set-based availability-aware filtering (`date`, `startTime`, `endTime`) are implemented and verified.
4. **Automated PostgreSQL integration test suite active:** Isolated `grydfynd_test` database configured (`application-test.yml`), with 8/8 JUnit 5 + MockMvc + PostgreSQL/PostGIS tests passing (`0` failures, `0` errors, `0` skipped).
5. **Approved Milestone 7–8 Roadmap Decisions Recorded:**
   - Milestone 7 split into **M7A** (REST calendar + maintenance blocks) and **M7B** (WebSocket real-time sync).
   - Dedicated SEO SSR slug routes (`/venues/{city}/{sport}/{slug}`) intentionally deferred to a future SEO milestone.
   - `booking_details.customer_id` nullable + walk-in customer name/phone snapshots approved for **Milestone 8** (not implemented yet).
   - Redis, RabbitMQ, and transactional outbox remain deferred and tracked in the roadmap.

---

## 2. Commercial Release Phases vs. Engineering Development Milestones

`PLAN.md` uses **"Phase"** in two different ways:
1. **Commercial Product Release Phases** (Section 5 Feature Inventory): `MVP`, `Phase 2`, `Phase 3`.
2. **12-Phase Engineering Delivery Plan** (Section 22 Complete Development Roadmap, Weeks 1–52).

Our active engineering tracker (`docs/milestones.md`) restructures the work into **10 Incremental Development Milestones** so that core inventory and booking correctness are proven before payments, POS, and marketplace layers are stacked on top.

### Mapping: Development Milestones (1–10) ↔ PLAN.md Section 22 & Commercial Releases

| Dev Milestone (`docs/milestones.md`) | Current Status | PLAN.md Sec 22 Equivalent | Commercial Release | Notes |
|---|---|---|---|---|
| **M1:** Project Foundation & Infrastructure | ✅ Complete (verified) | Phase 1 (partial: Spring Boot, Next.js, PG, Flyway V1) | MVP | Docker Compose, Redis, RabbitMQ, PgBouncer omitted in M1 |
| **M2:** Auth, RBAC & Multi-Tenant Foundation | ✅ Complete (live-verified) | Phase 1 (auth + tenant + staff) | MVP | Email/password + JWT + refresh rotation + 9 roles; OTP, Google OAuth, KYC deferred |
| **M3:** Venue, Ground, Operating Hours & Pricing | ✅ Complete (live-verified) | Phase 1 (venue/ground/pricing CRUD) | MVP | Integer paise, priority pricing rules, operating hours, normalized sports/amenities |
| **M4:** Inventory & Availability Engine | ✅ Complete (live-verified) | Phase 2 (AvailabilityService + DB constraint) | MVP | Unified `inventory_reservations` + GiST exclusion constraint (`V4`) |
| **M5:** Booking Engine & Concurrency | ✅ Complete (live-verified) | Phase 2 (BookingHoldService, expiry, cancel) | MVP | `V5` (`booking_details`, `idempotency_records`, `reservation_audit_events`), dev-only confirm |
| **M6:** Customer Marketplace & Discovery | ✅ Complete (verified) | Phase 5 (Marketplace & Search) | MVP | `V6` applied; PostGIS + `pg_trgm`, amenity AND, availability-aware search, `/search` & `/venues/[venueId]` verified; SEO slug routes deferred |
| **M7A:** Unified Owner Calendar (REST + Maint.) | ✅ Complete (verified) | Phase 2 (CalendarQueryService, Maintenance) | MVP | `V7` (`maintenance_details`), `/tenants/{id}/calendar`, Maintenance CRUD, Owner cancel, `/owner/calendar`, 14 PG tests |
| **M7B:** Unified Owner Calendar (WebSocket) | ✅ Complete (verified) | Phase 2 (WebSocket real-time sync) | MVP | Native `/ws` STOMP, JWT CONNECT + topic ACL, `AFTER_COMMIT` events, `useCalendarRealtime`, Playwright multi-session E2E |
| **M8:** Staff POS & Offline Bookings | ✅ Complete (verified) | Phase 2 + Phase 3 (Staff walk-in, cash/UPI recording) | MVP | `V8` (`customer_id` nullable, `payment_records`, `staff_ground_assignments`), `ReservationAcquisitionService`, `/tenants/{id}/pos/**`, `/staff/pos`, `/staff/bookings`, `/staff/calendar` |
| **M9:** Payments, Invoices & Financial Reporting | ⏳ Upcoming | Phase 3 + Phase 4 (Razorpay, webhooks, GST PDF, ledger) | MVP | Replaces `dev-confirmation-enabled` with real Razorpay flow |
| **M10:** Testing, Hardening & Deployment | ⏳ Upcoming | Phase 12 (Testcontainers, k6, CI/CD, AWS) | MVP | Formalizes unit, integration, concurrency, and load tests |
| **M11 (Proposed):** Notifications, Outbox & Admin Ops | ⏳ Not in current 10-milestone list | Phase 1/2/6/10/12 (Outbox, RabbitMQ, SES/MSG91/Wati, Admin KYC, QR check-in) | MVP / Phase 2 | Required to close remaining MVP items from `PLAN.md` |
| **M12 (Proposed):** Owner Analytics, CRM & SEO Growth | ⏳ Not in current 10-milestone list | Phase 5 + Phase 6 (Analytics, CRM, SEO landing pages, Sitemap, Reviews) | MVP / Phase 2 | Required for commercial MVP SEO & owner retention |
| **M13 (Proposed):** Memberships, Coupons & Equipment | ⏳ Not in current 10-milestone list | Phase 7 | Phase 2 | Post-MVP revenue expansion |
| **M14 (Proposed):** Open Games & Player Community | ⏳ Not in current 10-milestone list | Phase 8 | Phase 2 | Post-MVP community layer |
| **M15 (Proposed):** External Integrations (Playo/Hudle) | ⏳ Not in current 10-milestone list | Phase 9 | Phase 2 | Channel manager API adapters |
| **M16 (Proposed):** AI, Dynamic Pricing & ML Service | ⏳ Not in current 10-milestone list | Phase 10 | Phase 2 / Phase 3 | Python ML advisory service, WhatsApp bot |
| **M17 (Proposed):** Tournaments & Academies | ⏳ Not in current 10-milestone list | Phase 11 | Phase 3 | Advanced multi-ground & recurring bookings |

---

## 3. Core Architectural Invariants Verification

### 3.1 Single Authoritative Inventory (`Calendar is King`)
- **Status:** ✅ **VERIFIED in PostgreSQL and Java source.**
- Every booking and slot-blocking state lives in a single table: `public.inventory_reservations` (`V4__inventory_reservations_and_slot_config.sql`).
- `AvailabilityService` / `SlotGenerationService` reads directly from `InventoryReservationRepository.findBlockingReservations(...)`.
- `BookingHoldService` writes directly to `inventory_reservations` and attaches 1:1 business metadata in `booking_details` (`V5`).
- No separate `booking_holds`, `bookings`, or `maintenance_blocks` tables exist, eliminating cross-table synchronization bugs.

### 3.2 Database Overlap Prevention (Holds, Confirmed Bookings, Maintenance)
- **Status:** ✅ **VERIFIED directly via PostgreSQL `\d+ inventory_reservations`.**
- Constraint `excl_no_overlapping_reservations`:
  ```sql
  EXCLUDE USING gist (
      ground_id WITH =,
      tstzrange(start_time, end_time, '[)'::text) WITH &&
  )
  WHERE (reservation_status::text = ANY (ARRAY[
      'HELD'::character varying,
      'PAYMENT_PENDING'::character varying,
      'CONFIRMED'::character varying,
      'MAINTENANCE'::character varying
  ]::text[]))
  ```
- Uses half-open intervals `[start_time, end_time)` so adjacent bookings (e.g., `10:00–11:00` and `11:00–12:00`) do not collide.
- Non-blocking states (`CANCELLED`, `EXPIRED`) are excluded from the partial GiST index, immediately releasing slots upon cancellation or expiry.
- `BookingHoldService` catches `DataIntegrityViolationException` and maps it to `SlotUnavailableException` (HTTP `409 Conflict`).

---

## 4. Major Architectural Deviations Summary

| Area | `PLAN.md` Design | Actual Implementation | Assessment |
|---|---|---|---|
| **Inventory Schema** | 3 separate tables (`booking_holds`, `bookings`, `maintenance_blocks`) | Single `inventory_reservations` table + 1:1 `booking_details` (`V4`/`V5`) | **Positive improvement** — single GiST constraint prevents overlaps across holds, bookings, and maintenance atomically. |
| **JWT Signing** | RS256 asymmetric with AWS Secrets Manager | HS256 symmetric (`JwtService.java`) with hardcoded dev fallback secret | **Acceptable for dev; must harden before prod** (externalize secret / rotate to RS256). |
| **Redis & RabbitMQ** | Redis 3-layer lock + availability cache; RabbitMQ + `outbox_events` | Not installed/configured; PostgreSQL-only concurrency & synchronous execution | **Intentional simplification** for M1–M6; Redis cache & Outbox/RabbitMQ needed before M9/M10 scale. |
| **Sports & Amenities** | `ground_sports` M:N join; boolean amenity columns on `venues` | `grounds.sport_id` 1:N FK; normalized `amenities` + `venue_amenities` M:N (`V3`) | **Positive improvement** for catalog extensibility; prevents multi-sport single ground unless modeled as separate grounds. |
| **Operating Hours** | `operating_hours.ground_id NOT NULL`, `day_of_week 0..6` | `operating_hours.venue_id NOT NULL`, `ground_id` nullable, `day_of_week 1..7` (`V3`) | **Positive improvement** — ISO-8601 weekday (`1=Mon..7=Sun`) and venue-level defaults. |
| **Public Discovery** | `marketplace` / `VenueSearchService`, `/api/v1/venues/{slug}`, SSR + Google Maps | `com.grydfynd.discovery` using `NamedParameterJdbcTemplate` + PostGIS + `pg_trgm`, `/api/v1/discovery/*`, CSR pages | **Incomplete (M6)** — currently fails compile; lacks SSR SEO slug routes (`/venues/{city}/{sport}/{slug}`). |
| **Automated Testing** | JUnit 5 + Mockito (60%), Testcontainers (30%), Playwright (10%), k6 | Only `GrydFyndApplicationTests.java` (contextLoads); live verification via PowerShell scripts | **Technical debt** — no automated regression suite in Maven `mvn test`. |

---

## 5. Critical Issues & Deviations Affecting Future Milestones

1. **Milestone 6 Uncompiled & Unmigrated Blocker (Immediate):**
   - `VenueDiscoveryRepository.java:52` has an invalid Java text block concatenation (`""" + distanceExpr + """ AS distance_meters` without newline after opening `"""`).
   - `V6__marketplace_discovery.sql` has not run against PostgreSQL.
2. **Milestone 7 (Unified Owner Calendar) Status:**
   - **M7A (Complete & Verified):** `V7__calendar_and_maintenance.sql` (`maintenance_details`), `CalendarQueryService`, `CalendarSummaryService`, `MaintenanceService`, owner cancellation, and `/owner/calendar` (Day/Week/Month + 30s REST polling) are complete.
   - **M7B (Complete & Verified):** `spring-boot-starter-websocket`, `WebSocketConfig`, `StompAuthenticationInterceptor`, `StompAuthorizationInterceptor`, `WebSocketSessionRegistry`, `AFTER_COMMIT` `CalendarChangedEvent` publishing across all booking/maintenance/config flows, and frontend `useCalendarRealtime` / `CalendarConnectionStatus` are complete. See [realtime-calendar.md](realtime-calendar.md).
3. **Milestone 8 (Staff POS, Guest Customers & Offline Payments) Status:**
   - **Complete & Verified (`V8__assisted_bookings_and_guest_customers.sql`):** Resolved the nullable `booking_details.customer_id` schema blocker with guest snapshots (`customer_name`, `customer_phone`, `customer_email`), `BookingSource` extensions (`WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`), shared `ReservationAcquisitionService`, privacy-preserving customer lookup, `OfflinePaymentService` (`CASH`, `UPI_OFFLINE`, partial & full balances), optional `staff_ground_assignments`, and Staff POS UI. See [staff-pos.md](staff-pos.md) and [offline-payment-recording.md](offline-payment-recording.md).
4. **Milestone 9 (Payments, Refunds, Ledger & Reporting) Status:**
   - **M9A (Complete & Verified — WireMock/PostgreSQL/Simulated E2E):** `V9__payment_foundation.sql` (`payment_attempts`, `webhook_events`, `payment_compensations`, `tenant_billing_configs`, extended `payment_records` preserving `STAFF_RECORDED` vs `GATEWAY_VERIFIED`/`SIMULATED_DEV`), `PaymentGateway` + `RazorpayPaymentGateway` (disabled by default via `PAYMENT_GATEWAY_ENABLED=false`), bounded `PAYMENT_PENDING` deadline expiry (`10m + 5m` max cap), persistent HMAC-SHA256 webhook inbox, shared `PaymentOrchestrationService`, durable late-payment compensations (no auto-reacquisition), and `/checkout/[bookingId]` recovery UI. **32/32 backend tests** + **5/5 Playwright E2E tests** passing. Live Razorpay sandbox verification remains **BLOCKED — CREDENTIALS REQUIRED**. See [payment-architecture.md](payment-architecture.md).
   - **M9B (Complete & Verified — WireMock/PostgreSQL/Simulated E2E):** `V10__refunds_and_payment_reconciliation.sql` (`cancellation_policies`, `refunds`, `refund_audit_events`, `payment_corrections`, `reconciliation_cases`, `reconciliation_work_items`), policy-governed paid booking cancellations across online/Calendar/POS (`BookingCancellationService`, `CancellationPolicyService`), Razorpay + simulated refund adapters, offline CASH/UPI_OFFLINE refunds (`OfflineRefundService`), immutable payment corrections (`PaymentCorrectionService`), `FOR UPDATE SKIP LOCKED` reconciliation worker & compensation executor (`ReconciliationWorker`, `PaymentCompensationService`), refund & reconciliation UI (`/owner/refunds`, `/owner/refunds/[refundId]`, `/admin/finance/reconciliation`), and `/actuator/info` metrics. **41/41 backend tests** + **6/6 Playwright E2E tests** passing across **30 Next.js routes**. Live Razorpay sandbox verification remains **BLOCKED — CREDENTIALS REQUIRED**. See [refund-architecture.md](refund-architecture.md) and [reconciliation-engine.md](reconciliation-engine.md).
   - **M9C (Complete & Verified — WireMock/PostgreSQL/Simulated E2E):** `V11__financial_ledger_and_posting.sql`, `V12__commission_and_settlement_accruals.sql`, and `V13__financial_documents.sql`, append-only balanced double-entry ledger with PostgreSQL enforcement triggers, idempotent `AFTER_COMMIT` financial posting & safe backfill, commercial-isolation commission snapshots (`production-commission-enabled=false`), settlement accruals & batch preparation (`APPROVED`, `payout-execution-enabled=false`), sequential non-tax Apache PDFBox documents (`PAYMENT_RECEIPT`, `REFUND_RECEIPT`, `SETTLEMENT_STATEMENT`, GST disabled by default), tenant-scoped trial balance & integrity checks, and Owner/Admin Finance UI (`/owner/finance/*`, `/admin/finance/*`). **49/49 backend tests** + **7/7 Playwright E2E tests** passing across **36 Next.js routes**. Live Razorpay sandbox verification remains **BLOCKED — CREDENTIALS REQUIRED**. See [financial-ledger.md](financial-ledger.md), [commission-engine.md](commission-engine.md), [settlement-accruals.md](settlement-accruals.md), and [financial-documents.md](financial-documents.md).
   - **M9D (Upcoming — Awaiting Approval):** External bank payout execution (Razorpay Route / bank disbursement), statutory GST invoicing activation (`tax-invoicing-enabled=true`), and scheduled financial exports / owner tax reports.
5. **Security & Authorization Minor Bugs Observed:**
   - `BookingConfirmationService` and `BookingService` throw `SecurityException` on cross-user access, which `GlobalExceptionHandler` maps to `401 Unauthorized` instead of `403 Forbidden`.
   - `JwtService` has a hardcoded fallback secret string in `@Value` — safe only for local dev.

---

## 6. Updated Proposed Roadmap (Preserving M1–M6, Covering All PLAN.md Scope)

| Milestone | Scope | Target Commercial Phase |
|---|---|---|
| **M1–M5** | Foundation, Auth/RBAC/Tenants, Venues/Grounds/Pricing, Inventory/GiST, Booking Hold/Confirm/Cancel | MVP (Done) |
| **M6 (Finish)** | Fix `VenueDiscoveryRepository`, apply `V6`, add availability-aware & amenity filtering, `VenueService` location sync, SEO SSR pages & `sitemap.xml`/`robots.txt` | MVP |
| **M7** | Unified Owner Calendar (Day/Week/Multi-ground), Maintenance Block CRUD + conflict warning, WebSocket real-time updates, Rescheduling | MVP |
| **M8** | Staff POS (≤3-tap walk-in/phone/WhatsApp/external manual entry), guest customer handling, cash/offline UPI recording, QR check-in | MVP |
| **M9** | Razorpay gateway + Cashfree abstraction, idempotent webhooks, payment-aware hold expiry, refunds, GST tax invoices (PDF), financial ledger & settlements | MVP |
| **M10** | Testcontainers (PG + Redis), JUnit concurrency suite (100+ threads), k6 load test (500 VUs), Playwright E2E, CI/CD, Docker/AWS hardening | MVP |
| **M11** | Auth completeness (MSG91 OTP, Google OAuth, email/phone verification, password reset, force-logout-all), Transactional Outbox + RabbitMQ + Notifications (SES/SMS/WhatsApp) | MVP / Phase 2 |
| **M12** | Platform Admin Console (KYC approval, commission config, payout approval, audit log viewer), Owner Analytics & CRM, Reviews & Favourites, Map view | MVP / Phase 2 |
| **M13** | Memberships & Booking Credits, Coupons, Equipment Inventory & Reservations | Phase 2 |
| **M14** | Open Games & Player Community (host, join, waitlist, auto-promotion) | Phase 2 |
| **M15** | External Channel Integrations (Playo/Hudle API adapters, nightly reconciliation) | Phase 2 |
| **M16** | AI Owner Assistant, Dynamic Pricing Engine, Python ML Demand Forecasting, WhatsApp Chatbot | Phase 2 / Phase 3 |
| **M17** | Tournaments & Academies (fixtures, brackets, recurring batch reservations) | Phase 3 |
