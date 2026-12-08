# GrydFynd — Unified Owner Calendar & Maintenance Architecture (Milestone 7A)

> **Milestone:** M7A (REST-based Unified Owner Calendar & Maintenance Management)  
> **Guiding Principle:** Calendar is King — Single Authoritative Inventory (`inventory_reservations`)  
> **Scope Note:** M7B (WebSocket / STOMP real-time synchronization) is intentionally excluded from M7A and scheduled next.

---

## 1. Architecture & Relationship to Authoritative Inventory

The Unified Owner Calendar is a **read projection** directly backed by `public.inventory_reservations`.

- **Zero Duplicate Inventory Tables:** No separate `calendar_events` or standalone `maintenance_blocks` interval table exists.
- **Database Overlap Guard:** Every blocking state (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`) on the same `ground_id` is protected by PostgreSQL's partial GiST exclusion constraint:
  ```sql
  EXCLUDE USING gist (
      ground_id WITH =,
      tstzrange(start_time, end_time, '[)') WITH &&
  )
  WHERE (reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE'))
  ```
- **Half-Open Semantics `[start_time, end_time)`:** Adjacent reservations (e.g. `14:00–15:00` and `15:00–16:00`) are valid and non-conflicting across bookings and maintenance alike.

---

## 2. Database Migration (`V7__calendar_and_maintenance.sql`)

- **`maintenance_details` (1:1 supplementary metadata):**
  - References `inventory_reservations(id)` (`UNIQUE`, `NOT NULL`), `tenants(id)`, and `users(id)` (`created_by`, `updated_by`, `released_by`).
  - Stores `reason`, `notes`, `released_at`, `release_reason`, `created_at`, and `updated_at`.
  - Does **not** store start/end times or status — time intervals and blocking state remain authoritative in `inventory_reservations`.
- **Indexing Strategy:**
  - `idx_maintenance_details_tenant ON maintenance_details (tenant_id, created_at DESC)`
  - `idx_inv_res_tenant_time ON inventory_reservations (tenant_id, start_time, end_time)` for tenant-wide bounded calendar queries.
- **Deferred Walk-in Schema (`M8`):** `booking_details.customer_id` remains `NOT NULL` in M7A.

---

## 3. Range Query Design

`CalendarQueryRepository.findReservationsInRange` executes a single bounded SQL query via `NamedParameterJdbcTemplate`:

```sql
WHERE r.tenant_id = :tenantId
  AND r.ground_id IN (:groundIds)
  AND r.start_time < :rangeEnd
  AND r.end_time   > :rangeStart
ORDER BY r.start_time ASC, r.ground_id ASC, r.id ASC
```

- Captures reservations starting before `rangeStart` that overlap into the window (including overnight bookings spanning midnight).
- Captures reservations ending after `rangeEnd` that overlap out of the window.
- Bounded to configurable limits: `grydfynd.calendar.max-range-days: 31` and `grydfynd.calendar.max-grounds: 50` (requests exceeding limits fail cleanly with HTTP `400 Bad Request`).

---

## 4. API Contracts

### Calendar Endpoints (`/api/v1/tenants/{tenantId}/calendar`)
| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/tenants/{tenantId}/calendar` | Bounded Day/Week/Month projection with grounds, operating hours, and events |
| `GET` | `/api/v1/tenants/{tenantId}/calendar/summary` | Operational counts, clipped durations, operating-hours intersection, utilization % |
| `GET` | `/api/v1/tenants/{tenantId}/calendar/events/{reservationId}` | Detailed event inspector (customer contact fields gated by role) |
| `POST` | `/api/v1/tenants/{tenantId}/calendar/events/{reservationId}/cancel` | Owner/manager cancellation delegating to `BookingCancellationService` |

### Maintenance Endpoints (`/api/v1`)
| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/api/v1/grounds/{groundId}/maintenance-blocks` | Create maintenance block (`201 Created` or `409 Conflict`) |
| `GET` | `/api/v1/grounds/{groundId}/maintenance-blocks` | List maintenance blocks (including released history via `includeReleased=true`) |
| `PATCH` | `/api/v1/maintenance-blocks/{reservationId}` | Edit maintenance interval/reason/notes with row lock & GiST validation |
| `DELETE` | `/api/v1/maintenance-blocks/{reservationId}` | Release maintenance block (`MAINTENANCE → CANCELLED`), preserving audit trail |

---

## 5. Authorization Matrix (`TenantAccessService`)

| Action | `PLATFORM_ADMIN` | `VENUE_OWNER` | `VENUE_MANAGER` | `GROUND_STAFF` | `CUSTOMER` |
|--------|:---:|:---:|:---:|:---:|:---:|
| Read Calendar & Summary | ✅ | ✅ (own tenant) | ✅ (own tenant) | ✅ (own tenant) | ❌ (403) |
| View Event Customer Contacts | ✅ | ✅ (own tenant) | ✅ (own tenant) | ❌ (redacted) | ❌ (403) |
| Create/Edit/Release Maintenance | ✅ | ✅ (own tenant) | ✅ (own tenant) | ❌ (403) | ❌ (403) |
| Owner Cancel Booking | ✅ | ✅ (own tenant) | ✅ (own tenant) | ❌ (403) | ❌ (403) |

Revoked or deleted memberships (`MembershipStatus != ACTIVE` or `deleted_at IS NOT NULL`) immediately receive HTTP `403 Forbidden`. Cross-tenant ground or reservation UUIDs are rejected with `403 Forbidden`.

---

## 6. Maintenance & Cancellation Lifecycles & Concurrency Control

- **Creation Policies:**
  - Historical intervals (`startTime < now`) are rejected (`400 Bad Request`).
  - Maintenance is permitted outside normal operating hours and without pricing rules.
  - Blocked on `INACTIVE` grounds/venues; permitted on `ACTIVE` and `MAINTENANCE` grounds.
  - Stale expired `HELD` rows overlapping the target interval are lazily expired first.
- **Concurrency Control:**
  - PostgreSQL `excl_no_overlapping_reservations` (SQLSTATE `23P01`) throws `DataIntegrityViolationException` → mapped to `SlotUnavailableException` (`409 Conflict`) with full transaction rollback (zero orphan `maintenance_details` rows).
  - Concurrent edits, releases, confirmations, and cancellations acquire `PESSIMISTIC_WRITE` row locks (`InventoryReservationRepository.findByIdForUpdate`).
- **Maintenance Release:** Transitions `MAINTENANCE → CANCELLED` (non-blocking), sets `released_at`/`released_by`/`release_reason`, records `ReservationAuditEvent`, and immediately restores customer availability.
- **Owner Cancellation:** Reuses `BookingCancellationService` (`HELD`/`CONFIRMED → CANCELLED`). In M8, cancellation of bookings with recorded payments (`collectedPaise > 0`) is safely rejected (`409 Conflict`); automated refunds remain deferred to M9.
- **M8 Assisted Booking & Payment Details:** `CalendarToolbar` (`+ Create Booking`) opens `AssistedBookingModal` backed by `/api/v1/tenants/{tenantId}/pos/bookings`. `CalendarQueryRepository` safely resolves nullable `customer_id` guest snapshots, external platform metadata, and payment status (`UNPAID`/`PARTIALLY_PAID`/`PAID`), while redacting customer contact & financial fields for unauthorized `GROUND_STAFF` and scoping restricted staff to their `staff_ground_assignments`. See [staff-pos.md](staff-pos.md).

---

## 7. Timezone, Operational Summaries & Frontend Calendar

- **Timezone Handling:** All backend responses emit ISO-8601 timestamps in the venue's configured timezone (default `Asia/Kolkata`). Frontend utilities (`frontend/src/lib/calendar/timezone.ts`) compute offsets and day/week/month boundaries via `Intl.DateTimeFormat` against `venueTimezone` (Monday week start).
- **Operational Summary Metrics:**
  - Intersects clipped reservation intervals with actual ground/venue operating windows in `venueTimezone`.
  - Maintenance outside operating hours adds to `maintenanceTotalMinutes` but **0** to `maintenanceOperatingMinutes`, so off-hours work never reduces bookable hours.
  - `utilizationPercentage = (confirmedOperatingMinutes / scheduledOperatingMinutes) * 100` (returns `0.0` safely when `scheduledOperatingMinutes == 0`).
  - Does not fabricate collected revenue.
- **Calendar Library & Licensing Decision:**
  - Standard free `@fullcalendar/react` lacks multi-ground side-by-side resource columns (`resourceTimeGridDay` / `resourceTimeline` require commercial **FullCalendar Premium** licenses) and requires extra plugins for named IANA venue timezones. `react-big-calendar` adds legacy date-adapter overhead and heavy CSS overrides.
  - Selected a lightweight, zero-license custom Tailwind + React resource calendar (`CalendarDayView`, `CalendarWeekView`, `CalendarMonthView`, `OwnerCalendar`) reusing GrydFynd's design tokens, resulting in minimal bundle overhead and exact venue-timezone rendering.
- **REST Polling Strategy (M7A):**
  - Initial fetch, filter/range/venue/tenant refetch, manual refresh, immediate post-mutation refetch, and **30-second bounded polling** (`useOwnerCalendar.ts`).
  - Polling pauses automatically when `document.hidden === true`, component unmounts, or user logs out. `AbortController` + request sequence tokens prevent stale responses from overwriting newer selections.
- **Future M7B WebSocket Upgrade:**
  - `useOwnerCalendar` encapsulates fetch/refresh state alongside `useCalendarRealtime` (M7B), subscribing to `/topic/tenants/{tenantId}/venues/{venueId}/calendar` events to trigger debounced/coalesced (`350ms` / max `1500ms`) REST reconciliation while preserving PostgreSQL as final authority. See [realtime-calendar.md](realtime-calendar.md).
