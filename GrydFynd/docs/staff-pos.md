# GrydFynd — Staff POS & Multi-Channel Assisted Booking Architecture (Milestone 8)

> **Milestone:** M8 (Staff POS, Guest Customers & Multi-Channel Assisted Bookings)  
> **Guiding Principle:** Calendar is King — every booking channel (`CUSTOMER_APP`, `WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`) acquires inventory atomically in PostgreSQL `inventory_reservations` guarded by `excl_no_overlapping_reservations`.

---

## 1. Multi-Channel Reservation Architecture

All customer self-service and staff-assisted reservations share a single acquisition domain (`ReservationAcquisitionService`):
- **Single Source of Truth:** `inventory_reservations` (`V4`), with PostgreSQL `EXCLUDE USING gist (ground_id WITH =, tstzrange(start_time, end_time, '[)') WITH &&)` across blocking states (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`).
- **Direct Confirmation:** Assisted bookings (`WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL`) bypass temporary holds and atomically insert a `CONFIRMED` (`ReservationType.BOOKING_CONFIRMED`, `expiresAt = null`) interval unless blocked by an existing reservation, active hold, or maintenance block.
- **No Priority Overrides:** Staff POS never auto-cancels existing active customer holds or maintenance blocks; overlapping requests deterministically fail with HTTP `409 Conflict` (`SlotUnavailableException`).
- **Calendar & Real-Time Synchronization:** Every committed assisted reservation publishes `CalendarChangedEvent` (`BOOKING_CREATED`) strictly `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` to `/topic/tenants/{tenantId}/venues/{venueId}/calendar` with zero customer PII or financial totals.

---

## 2. Booking Source Classification Rules

GrydFynd keeps booking metadata cleanly orthogonal:
- **Booking Source (`booking_details.booking_source`):** Where the booking originated:
  - `CUSTOMER_APP` — Customer self-service marketplace
  - `WALK_IN` — Walk-in customer at facility desk
  - `PHONE` — Customer phone call entered by staff/owner
  - `WHATSAPP` — WhatsApp conversation manually recorded by staff/owner (no Business API automation in M8)
  - `OWNER_CREATED` — Direct owner/manager house or operator reservation (`VENUE_OWNER`/`VENUE_MANAGER`/`PLATFORM_ADMIN` only)
  - `EXTERNAL` — Manually recorded third-party booking (requires `externalPlatformName` and `externalBookingReference`; unique per `(tenant_id, LOWER(platform), LOWER(ref))`)
  - `STAFF_POS` — Preserved for backward enum compatibility
- **Booking Actor (`booking_details.created_by_user_id`):** Authenticated operator account creating the reservation. Never inferred from `booking_source`.
- **Customer (`customer_id` / `customer_name` / `customer_phone`):** Who uses the facility (registered user or guest snapshot).

---

## 3. Guest Customer Model & Data Privacy Policy

- **Database Migration (`V8__assisted_bookings_and_guest_customers.sql`):**
  - Relaxes `booking_details.customer_id` to `NULL` (`DROP NOT NULL`) while preserving foreign key integrity when populated.
  - Adds `customer_name`, `customer_phone`, `customer_email`, `created_by_user_id`, `operational_notes`, `external_platform_name`, `external_booking_reference`.
  - Safely backfills existing registered rows from `users` / `inventory_reservations` without fabricating any missing data.
- **Zero Shadow Accounts & No Implicit Linking:** Guest bookings never insert rows into `users` and are never automatically linked to existing accounts by matching phone or name.
- **Privacy-Preserving Customer Lookup (`POST /api/v1/tenants/{tenantId}/pos/customers/lookup`):**
  - Accepts only exact `customerId` or exact >=10-digit normalized phone number (returned only when unique).
  - Rate-limited (`30 requests / 60s` per actor/tenant, HTTP `429`), returns only `customerId`, `fullName`, and `phone` (zero passwords, roles, or unrelated booking history).
- **Redaction & Access Isolation:** `GET /api/v1/bookings/me` strictly returns bookings matching the authenticated `customer_id`; guest bookings never appear in any customer account. `GROUND_STAFF` access to historical tenant contact details is restricted per tenant RBAC.

---

## 4. Walk-In Start-Time & Operating-Hours Policy

- **Shared Slot Alignment:** All assisted channels validate `ground_status = ACTIVE`, `venue_status = ACTIVE`, venue-timezone `operating_hours` (ground-level override or venue default), `duration == ground.slot_duration_minutes`, and slot-grid boundary alignment from opening time.
- **Current In-Progress Slot Grace (`WALK_IN` only):** Walk-in players arriving mid-slot may acquire the currently running grid slot (`start < now < end`) only when at least **15 minutes** remain before `endTime` and no blocking reservation overlaps `[start, end)`.
- **Historical Cutoff:** Completed intervals (`endTime <= now`) are unconditionally rejected across every channel.

---

## 5. Staff Authorization Matrix (`TenantAccessService`)

| Capability | `PLATFORM_ADMIN` | `VENUE_OWNER` | `VENUE_MANAGER` | `GROUND_STAFF` | `CUSTOMER` |
|---|---|---|---|---|---|
| Access POS Venues / Availability / Quote | Yes | Yes | Yes | Assigned grounds (or all tenant if unassigned) | 403 Denied |
| Create `WALK_IN` / `PHONE` / `WHATSAPP` / `EXTERNAL` | Yes | Yes | Yes | Assigned ground scope | 403 Denied |
| Create `OWNER_CREATED` | Yes | Yes | Yes | 403 Denied | 403 Denied |
| Record Initial / Later Offline Payments | Yes | Yes | Yes | Only if `can_collect_offline_payments = true` | 403 Denied |
| Cancel Unpaid Confirmed Booking | Yes | Yes | Yes | 403 Denied | Own bookings only |
| View Financial POS Summary Figures | Yes | Yes | Yes | Redacted (`financialsVisible = false`) | 403 Denied |
| Update Staff Ground Assignments & Payment Permission | Yes | Yes | 403 Denied | 403 Denied | 403 Denied |

---

## 6. Pricing, Quote Consistency & Conflict Recovery

- **Quote Endpoint (`POST /api/v1/tenants/{tenantId}/pos/quote`):** Evaluates `PricingCalculationService.findMatchingRule`, operating hours, and real-time slot occupancy without locking inventory.
- **Final Server Validation:** Booking confirmation always recalculates authoritative pricing inside the write transaction. If the caller supplies `expectedPricePaise` from an earlier quote and pricing changed concurrently, the backend returns HTTP `409 Conflict` (`PriceChangedException`) for staff review rather than silently charging a different amount.
- **Frontend Conflict Recovery (`409`):** Both `/staff/pos` and `AssistedBookingModal` retain customer inputs, clear only the contested slot selection, refresh authoritative availability, and rotate the `Idempotency-Key` only on real conflicts (keeping the original key on network failures for safe idempotent retry).
- **Printable Acknowledgement:** Both `/staff/pos` success view and `/staff/bookings/[bookingId]` render `BookingReceipt` (print-friendly `@media print` acknowledgement clearly marked non-tax until Milestone 9 GST invoicing).
