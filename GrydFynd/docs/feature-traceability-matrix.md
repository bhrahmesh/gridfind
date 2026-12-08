# GrydFynd — Feature Traceability Matrix

> **Audit Date:** 2026-11-30  
> **Baseline:** [PLAN.md](../PLAN.md) Section 5 (Complete Feature Inventory, Modules A–L)  
> **Statuses Used:**
> - `IMPLEMENTED AND VERIFIED` — Code exists, compiles, migrated, and verified end-to-end.
> - `IMPLEMENTED BUT UNVERIFIED` — Code exists & compiles, not yet verified by automated/live test.
> - `PARTIALLY IMPLEMENTED` — Some slices exist, or code exists on disk uncompiled/unmigrated (e.g., M6 draft).
> - `NOT IMPLEMENTED` — Not yet built.
> - `INTENTIONALLY DEFERRED` — Deferred to a post-MVP / later milestone per roadmap.
> - `ARCHITECTURE MODIFIED` — Implemented using a different architectural mechanism than `PLAN.md`.

---

## Module A: User Management & Authentication

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Deviation / Notes | Proposed Milestone |
|---|---|---|---|---|---|---|---|
| Email + password registration | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2 | `AuthController.register`, `AuthService`, `V2__auth_and_tenants.sql` (`users`) | Password required (`NOT NULL` in `V2`) | Done (M2) |
| Mobile OTP login/registration (MSG91) | P0 | MVP | `NOT IMPLEMENTED` | — | — | Deferred during M2 email/password MVP auth | M11 |
| Google OAuth 2.0 | P1 | MVP | `NOT IMPLEMENTED` | — | — | No OAuth columns in `V2` `users` | M11 |
| JWT authentication with refresh token rotation | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2 | `JwtService`, `RefreshTokenService`, `refresh_sessions` (`V2`) | HS256 instead of RS256; HttpOnly cookie + family reuse detection | Done (M2); harden to RS256 in M10 |
| Role-based access control (9 roles) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2 | `RoleType.java`, `V2` `roles` table (9 roles seeded) | Matches all 9 roles | Done (M2) |
| Multi-tenant permission isolation | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2, M3 | `TenantService`, `VenueService.verifyTenantAccess`, `tenant_memberships` | Service-layer check + membership table (no ThreadLocal `TenantContext`) | Done (M2/M3) |
| User profile (name, photo, phone, language) | P0 | MVP | `PARTIALLY IMPLEMENTED` | M2 | `UserController` (`/me`), `User.java` (`fullName`, `phone`, `profilePhotoUrl`, `languagePreference`) | Profile GET/PATCH works; photo upload (S3) & i18n switching not implemented | M11 / M13 |
| Email & phone verification | P0 | MVP | `NOT IMPLEMENTED` | — | `email_verified`, `phone_verified` columns exist in `V2` `users` | Columns exist (`DEFAULT FALSE`) but no verification flow/endpoints | M11 |
| Password reset via email | P0 | MVP | `NOT IMPLEMENTED` | — | — | No forgot/reset password endpoints | M11 |
| Session management & active device list | P1 | MVP | `NOT IMPLEMENTED` | — | `refresh_sessions` exists in `V2` | No endpoint to list active devices/sessions | M11 |
| Force logout all devices | P1 | MVP | `NOT IMPLEMENTED` | — | `RefreshTokenService` supports family revocation | No `/logout-all` endpoint | M11 |
| Account suspension (admin action) | P0 | MVP | `PARTIALLY IMPLEMENTED` | M2 | `AccountStatus` enum & `users.account_status` (`V2`) | Column/enum exist; no admin suspension API | M12 |
| Soft account deletion (DPDP Act) | P1 | MVP | `PARTIALLY IMPLEMENTED` | M2 | `users.deleted_at` column (`V2`) | Column exists; no customer self-delete or 30-day anonymization job | M11 |
| Privacy & marketing consent management | P1 | MVP | `NOT IMPLEMENTED` | — | — | `marketing_consent`, `whatsapp_consent` omitted from `V2` | M11 |
| Staff sub-accounts under venue tenant | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2 | `TenantController` (`POST/GET/DELETE /tenants/{id}/members`), `tenant_memberships` | Uses `tenant_memberships` instead of `staff_assignments` | Done (M2) |
| No-show count tracking | P1 | MVP | `NOT IMPLEMENTED` | — | — | `no_show_count` omitted from `V2`; depends on QR check-in | M12 |

---

## Module B: Venue Discovery & Search

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Deviation / Notes | Proposed Milestone |
|---|---|---|---|---|---|---|---|
| Full-text venue search | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M6 | `V6__marketplace_discovery.sql` (`pg_trgm` GIN indexes), `VenueDiscoveryRepository.java` | Verified via `DiscoveryIntegrationTest` + live API | Done (M6) |
| GPS-based nearby venue discovery (PostGIS) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M6 | `V6` (`location GEOGRAPHY(POINT, 4326)`), `VenueDiscoveryRepository` (`ST_DWithin`/`ST_Distance`), `VenueService` + `VenueRepository.syncLocation` | Syncs on create & update; verified via `DiscoveryIntegrationTest` | Done (M6) |
| Filter: sport, date+time, price, facilities | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M6 | `DiscoveryService` (set-based batch availability + `PricingCalculationService`), `VenueDiscoveryRepository` (`amenityIds` AND filter), `FilterSidebar.tsx` | Zero N+1 batch evaluation before pagination; verified in `DiscoveryIntegrationTest` | Done (M6) |
| Map view (Google Maps JS API) | P1 | MVP | `NOT IMPLEMENTED` | — | — | Not started in M6 | M12 |
| Venue photo gallery (S3) | P0 | MVP | `PARTIALLY IMPLEMENTED` | M6 | `V6` (`venue_images` table), `VenueDetailDto.galleryImages` | Metadata table drafted in `V6`; no owner upload UI or S3 integration | M6 (metadata) / M10 (S3) |
| Venue video tour | P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M13+ |
| Ground dimensions & surface details | P1 | MVP | `PARTIALLY IMPLEMENTED` | M3, M6 | `Ground.java` (`groundType`, `surfaceType`, `capacity`), `PublicGroundDto.java` | `length_meters`, `width_meters` omitted from `V3` `grounds` | M6 / M12 |
| Facilities checklist (amenities) | P1 | MVP | `IMPLEMENTED AND VERIFIED` | M3 | `V3` (`amenities`, `venue_amenities`), `CatalogController` | Normalized M:N table instead of boolean columns | Done (M3) |
| Equipment availability display | P1 | MVP | `INTENTIONALLY DEFERRED` | — | — | Deferred with Module G | M13 |
| Ratings & reviews (booking-verified only) | P1 | MVP | `NOT IMPLEMENTED` | — | — | Excluded from M6 scope | M12 |
| Verified venue badge (admin-assigned) | P1 | MVP | `NOT IMPLEMENTED` | — | — | No `is_verified` column in `venues` | M12 |
| Venue comparison (up to 3) | P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M13+ |
| Favourite venues | P1 | MVP | `NOT IMPLEMENTED` | — | — | Excluded from M6 | M12 |
| Recently viewed venues | P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M13+ |
| SEO-friendly public venue pages (SSR) | P0 | MVP | `INTENTIONALLY DEFERRED` | M6 | `frontend/src/app/venues/[venueId]/page.tsx` | Functional UUID venue detail route preserved; dedicated SEO SSR slug routes `/venues/{city}/{sport}/{slug}` deferred per audit approval | M12 |
| City + sport landing pages (programmatic SEO) | P1 | MVP | `NOT IMPLEMENTED` | — | — | `/venues/[city]/[sport]` not created | M6 / M12 |
| OpenGraph + Schema.org structured data | P1 | MVP | `NOT IMPLEMENTED` | — | — | Not created | M6 / M12 |

---

## Module C: Centralized Booking Calendar

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Deviation / Notes | Proposed Milestone |
|---|---|---|---|---|---|---|---|
| Unified inventory (single source of truth) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M4, M5 | `V4` (`inventory_reservations` + `excl_no_overlapping_reservations`), `BookingHoldService` | Single table instead of 3 tables (`ARCHITECTURE MODIFIED`) | Done (M4/M5) |
| Online booking (player self-service) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5 | `BookingController`, `SlotCard.tsx`, `/checkout/[bookingId]` | Uses dev-only confirmation flag in M5; Razorpay in M9 | Done (M5) |
| Walk-in booking (staff ≤3 taps) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `PosController`, `AssistedBookingService`, `ReservationAcquisitionService`, `PosWorkspace.tsx`, `/staff/pos` | Direct `CONFIRMED` in `inventory_reservations` + 15-min remaining walk-in current-slot grace | Done (M8) |
| Phone booking entry (staff) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `BookingSource.PHONE`, `PosController`, `PosWorkspace.tsx` | Supports registered or guest snapshot + pay-later/offline pay | Done (M8) |
| Owner-created booking | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `BookingSource.OWNER_CREATED`, `AssistedBookingModal.tsx`, `CalendarToolbar.tsx` | Restricted to `VENUE_OWNER`/`VENUE_MANAGER`/`PLATFORM_ADMIN` | Done (M8) |
| WhatsApp booking (staff-assisted entry) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `BookingSource.WHATSAPP`, `PosController`, `PosWorkspace.tsx` | Manual staff entry (WhatsApp Business API remains M11+) | Done (M8) |
| External marketplace booking (manual entry) | P1 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `BookingSource.EXTERNAL`, `V8` (`uq_booking_external_ref_tenant`), `AssistedBookingService` | Manual entry with per-tenant/platform unique ref check | Done (M8) |
| External marketplace booking (API adapter) | P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Playo/Hudle APIs deferred | M15 |
| Maintenance block / ground closure | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M4, M7A | `V7` (`maintenance_details`), `MaintenanceService`, `MaintenanceController`, `MaintenanceBlockModal`, `MaintenanceEditModal` | GiST exclusion + pessimistic locking; zero separate interval table | Done (M7A) |
| Recurring booking (academy/team weekly) | P1 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Deferred to Phase 2 / M17 | M17 |
| Daily / weekly / monthly calendar views | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M7A | `CalendarController`, `CalendarDayView`, `CalendarWeekView`, `CalendarMonthView`, `/owner/calendar` | Custom Tailwind + venue-timezone `Intl` grid (REST + 30s polling); M7B adds WebSocket | Done (M7A) |
| Multi-ground simultaneous view | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M7A | `CalendarDayView.tsx`, `CalendarQueryService` | Side-by-side ground columns with horizontal scroll in Day view | Done (M7A) |
| Color-coded status (HELD/CONFIRMED/CANCELLED/MAINTENANCE) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M4, M7A | `CalendarEvent.tsx`, `CalendarLegend.tsx`, `SlotCard.tsx` | Accessible colors + icons + status labels across all 6 `ReservationStatus` states | Done (M7A) |
| Payment status on calendar | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `CalendarQueryRepository`, `CalendarQueryService`, `ReservationDetailsDrawer.tsx` | Derived `UNPAID`/`PARTIALLY_PAID`/`PAID` exposed to owners/managers (`GROUND_STAFF` redacted) | Done (M8) |
| Booking source tag (ONLINE/WALK-IN/PLAYO) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5, M7A, M8 | `BookingDetails.bookingSource`, `CalendarEvent.tsx`, `CalendarFilters.tsx` | Displays `ONLINE`/`WALK-IN`/`PHONE`/`WHATSAPP`/`OWNER`/`EXTERNAL`/`POS`/`MAINT` | Done (M8) |
| Real-time WebSocket calendar updates | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M7B | `WebSocketConfig`, `StompAuthenticationInterceptor`, `StompAuthorizationInterceptor`, `WebSocketSessionRegistry`, `CalendarEventListener` (`AFTER_COMMIT`), `useCalendarRealtime`, `CalendarConnectionStatus` | Native `/ws` STOMP + JWT `CONNECT` + topic ACL + `60s`/`30s` reconciliation; verified via JUnit 5 WebSocket + Playwright Chrome multi-session E2E | Done (M7B) |
| Conflict detection | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M4, M5, M7A | `V4` GiST exclusion + `BookingHoldService` + `MaintenanceService` | Verified across concurrent holds, maintenance blocks, edits, and releases | Done (M7A) |
| 10-minute hold with countdown timer | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5 | `BookingHoldService` (`holdDurationMinutes=10`), `HoldCountdown.tsx` | Clock-skew compensated countdown | Done (M5) |
| Hold expiry & slot release | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5 | `ReservationExpiryScheduler` (15s), `ReservationExpiryService`, lazy expiry | Payment-aware check deferred until M9 | Done (M5); extend in M9 |
| Waitlist management | P1 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M14 |
| Rescheduling workflow | P1 | MVP | `INTENTIONALLY DEFERRED` | — | — | Explicitly deferred from M7A (no drag-and-drop rescheduling yet) | Future Milestone |
| Cancellation workflow | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5, M7A | `BookingCancellationService`, `CalendarController.cancelReservation`, `OwnerCancellationDialog.tsx` | Customer + Owner/Manager cancellation sharing 1 lifecycle; refund calculation deferred to M9 | Done (M7A); extend in M9 |
| Booking history & audit | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5, M7A | `BookingService.getMyBookings`, `ReservationAuditEvent`, `MaintenanceDetails` | Immutable audit rows with `actor_user_id` populated on confirm/cancel/maintenance | Done (M7A) |
| Integration adapter framework (pluggable) | P0 | MVP | `NOT IMPLEMENTED` | — | — | No `BookingChannelAdapter` interface yet | M8 / M15 |
| Staff activity tracking on calendar | P1 | MVP | `PARTIALLY IMPLEMENTED` | M5 | `reservation_audit_events.actor_user_id` (`V5`) | Captured in DB; not surfaced in owner calendar UI | M7 / M8 |

---

## Module D: Payment Management

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Deviation / Notes | Proposed Milestone |
|---|---|---|---|---|---|---|---|
| Razorpay payment order creation | P0 | MVP | `IMPLEMENTED (WIREMOCK VERIFIED; SANDBOX BLOCKED)` | M9A | `PaymentOrderService`, `RazorpayPaymentGateway`, `V9` (`payment_attempts`) | Two-phase non-locking order creation; WireMock verified; live Razorpay sandbox blocked pending credentials | Complete (M9A); sandbox verification pending keys |
| UPI (Collect, Intent, QR) | P0 | MVP | `PARTIALLY IMPLEMENTED` | M9A | `RazorpayPaymentGateway` + Checkout flow `/checkout/[bookingId]` | Checkout SDK flow implemented; live UPI sandbox blocked pending keys | M9A / Sandbox |
| Card (debit/credit) & Net banking | P0/P1 | MVP | `PARTIALLY IMPLEMENTED` | M9A | `RazorpayPaymentGateway` + Checkout flow `/checkout/[bookingId]` | Supported via Razorpay Hosted Checkout integration; live sandbox blocked pending keys | M9A / Sandbox |
| Advance (token) & Full payment | P0 | MVP | `PARTIALLY IMPLEMENTED` | M9A | `PaymentOrderService`, `tenant_billing_configs` (`V9`) | M9A implements authoritative full-payment checkout; `advance_payment_*` schema reserved for M9B/M9C | Full done (M9A); advance later |
| Outstanding balance tracking + collection | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `OfflinePaymentService`, `OfflinePaymentController`, `BookingPaymentStatus`, `/staff/bookings/[bookingId]` | Serialized `FOR UPDATE` locking + idempotency across partial & full collections | Done (M8); gateway M9 |
| Razorpay webhook (idempotent) + HMAC-SHA256 | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M9A | `WebhookController`, `WebhookProcessingService`, `HmacSignatureVerifier`, `V9` (`webhook_events`) | Exact raw-body HMAC verification, PII minimization, inbox dedup, out-of-order protection & retry recovery | Done (M9A); live webhook needs keys |
| Cash & manual offline UPI recording by staff | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M8 | `V8` (`payment_records`), `OfflinePaymentService`, `PosWorkspace.tsx`, `BookingReceipt.tsx` | `STAFF_RECORDED` entries preserved compatibly alongside `GATEWAY_VERIFIED` (`V9`) | Done (M8) |
| Refund calculation & Razorpay refund API | P0 | MVP | `IMPLEMENTED AND VERIFIED (SIMULATED / WIREMOCK)` | M9A / M9B | `V10` (`refunds`, `cancellation_policies`), `RefundOrchestrationService`, `RazorpayPaymentGateway`, `OfflineRefundService`, `/owner/refunds` | Full policy preview, online/Calendar/POS paid cancellation refunds, WireMock/simulated refund execution & webhooks; live Razorpay sandbox **BLOCKED — CREDENTIALS REQUIRED** | Done (M9B; live keys needed) |
| Platform commission, settlement & 18% GST calculation | P0 | MVP | `IMPLEMENTED (COMMISSION & ACCRUALS LIVE; GST/PAYOUT GATED BY FLAG)` | M9A / M9C | `V9`, `V12` (`commission_policies`, `commission_snapshots`, `settlement_accruals`, `settlement_batches`), `CommissionCalculationService`, `SettlementBatchService` | Ledger commission & settlement accruals complete; `production-commission-enabled=false`, `tax-invoicing-enabled=false`, `payout-execution-enabled=false` | M9C done; M9D payout/GST |
| Payment reconciliation & orphaned payment recovery | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M9A / M9B | `V10` (`reconciliation_work_items`, `reconciliation_cases`), `ReconciliationWorker`, `PaymentRecoveryScheduler`, `/admin/finance/reconciliation`, `/actuator/info` | Lease-based `FOR UPDATE SKIP LOCKED` recovery queue, compensation auto-refunds, webhook dead-letter escalation, and operator console live | Done (M9B) |
| Duplicate payment prevention (idempotency) | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M5 / M9A | `idempotency_records` (`V5`), `payment_attempts` & `webhook_events` (`V9`) | Unique idempotency keys, `(gateway_name, gateway_payment_id)` uniqueness & `DUPLICATE_CAPTURE` compensation | Done (M9A) |
| Split payment across team members | P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M13+ |
| Payment history per booking & owner dashboard | P0/P1 | MVP | `IMPLEMENTED AND VERIFIED` | M9A / M9B / M9C | `/bookings/[bookingId]`, `/checkout/[bookingId]`, `/owner/finance/summary`, `/owner/finance/settlements`, `OwnerFinancialBalanceService`, `TenantFinanceController` | Online/offline payment history, refunds, balance summary, settlement batches & receipts | Done (M9C) |

---

## Module E: Invoice & Accounting

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Deviation / Notes | Proposed Milestone |
|---|---|---|---|---|---|---|---|
| Auto GST invoice, sequential numbering, receipts, credit notes | P0 | MVP | `IMPLEMENTED (RECEIPTS & STATEMENTS LIVE; GST GATED BY FLAG)` | M9C | `V13` (`financial_documents`, `financial_document_sequences`), `DocumentNumberService`, `DocumentGenerationService` | Non-tax sequential receipts (`PAYMENT_RECEIPT`, `REFUND_RECEIPT`, `SETTLEMENT_STATEMENT`); GST `TAX_INVOICE`/`CREDIT_NOTE` gated off (`tax-invoicing-enabled=false`) | M9C done; M9D GST toggle |
| Async PDF generation (iText/PDFBox) & email delivery | P0 | MVP | `PARTIALLY IMPLEMENTED` | M9C | `DocumentGenerationWorker`, `PdfGenerationService` (Apache PDFBox 3.0.3), `LocalDocumentStorageService` | `AFTER_COMMIT` async PDFBox generation + retry preserving document number; email delivery deferred to M11 | M9C PDF done; M11 email |
| WhatsApp PDF sharing | P1 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | Post-MVP | M11 / Phase 2 |
| Invoice download, duplicate prevention, audit trail, reports | P0/P1 | MVP | `IMPLEMENTED AND VERIFIED` | M9C | `BookingDocumentController`, `TenantFinanceController`, `FinancialAdminController`, `BookingDocumentsPanel`, `/owner/finance/documents`, `/admin/finance/trial-balance` | IDOR-protected Bearer PDF downloads, idempotent document jobs, trial balance & ledger explorer | Done (M9C) |

---

## Modules F, G, H: Memberships, Equipment & Open Games (All Phase 2)

| Module | Features | Priority | PLAN.md Phase | Status | Proposed Milestone |
|---|---|---|---|---|---|
| **F: Memberships** | Plans, purchase, discounts, atomic credits, expiry, auto-renew, cancel | P1/P2 | Phase 2 | `INTENTIONALLY DEFERRED` | M13 |
| **G: Equipment** | Venue catalog, atomic stock, booking reservation, return, damage, low-stock alerts | P1/P2 | Phase 2 | `INTENTIONALLY DEFERRED` | M13 |
| **H: Open Games** | Host game, guaranteed/fill-to-confirm, join, approval, waitlist, QR check-in, concurrency | P0/P1 | Phase 2 | `INTENTIONALLY DEFERRED` | M14 |

---

## Module I: SEO & Marketing

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Proposed Milestone |
|---|---|---|---|---|---|---|
| SEO URL `/venues/{city}/{sport}/{slug}`, SSR meta, canonicals | P0 | MVP | `NOT IMPLEMENTED` | — | Current routes use `/venues/[venueId]` | M6 / M12 |
| XML sitemap, `robots.txt`, Schema.org, OpenGraph, city+sport pages | P0/P1 | MVP | `NOT IMPLEMENTED` | — | — | M6 / M12 |
| Coupons, Referrals, Abandoned recovery, Peak analytics, WA marketing | P1/P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | M12 / M13 |

---

## Module J: Notifications

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Proposed Milestone |
|---|---|---|---|---|---|---|
| Booking/payment/expiry/cancel/refund/reminder notifications (SMS/Email/WA) | P0/P1 | MVP | `NOT IMPLEMENTED` | — | — | M11 |
| Transactional Outbox pattern (`outbox_events` + RabbitMQ) | P0 | MVP | `NOT IMPLEMENTED` | — | — | M9 / M11 |
| Push notifications (FCM) & membership expiry reminder | P1 | Phase 2 | `INTENTIONALLY DEFERRED` | — | — | M11 / M13 |

---

## Module K: Platform Administration

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Proposed Milestone |
|---|---|---|---|---|---|---|
| Owner & venue verification (KYC), customer mgmt, commission, settlements, disputes | P0 | MVP | `PARTIALLY IMPLEMENTED` | M2, M9C | `/admin/dashboard` (`M2`), `/admin/finance/*`, `FinancialAdminController`, `SettlementBatchService` | Platform finance ledger, trial balance, commission & settlement batch governance live (`M9C`); KYC & payout disbursement pending `M9D`/`M12` | M9C done; M9D/M12 |
| Integration health, audit log viewer, system health dashboard | P0/P1 | MVP | `PARTIALLY IMPLEMENTED` | M1, M5, M9B, M9C | `/actuator/health`, `/actuator/info` (`reconciliation`, `financialLedger`), `/admin/finance/reconciliation`, `/admin/finance/posting-review` | Reconciliation & accounting integrity dashboards live (`M9B`/`M9C`); general audit log viewer in `M12` | M12 |

---

## Module L: Additional Features

| Feature | Priority | PLAN.md Phase | Status | Dev Milestone | Evidence & Files | Proposed Milestone |
|---|---|---|---|---|---|---|
| Multi-location owner management | P0 | MVP | `IMPLEMENTED AND VERIFIED` | M2, M3 | `/owner/venues` switcher, `TenantService`, `VenueService` | Done (M3) |
| QR digital pass, QR check-in, no-show tracking | P1 | MVP | `NOT IMPLEMENTED` | — | — | M8 / M12 |
| Support ticket system | P2 | MVP | `NOT IMPLEMENTED` | — | — | M12 |
| Dynamic pricing (rule-based), attendance, expenses, P&L, CRM, fraud, disputes, i18n, offline PWA, AI assistant | P1/P2 | Phase 2 | `INTENTIONALLY DEFERRED` | — | Static `pricing_rules` implemented in M3; dynamic occupancy pricing deferred | M13–M16 |
| Demand forecasting (Python ML), Player chatbot | P2/P3 | Phase 3 | `INTENTIONALLY DEFERRED` | — | — | M16 |
