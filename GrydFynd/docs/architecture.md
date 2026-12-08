# GrydFynd — System Architecture (Phase 5)

## Overview

GrydFynd is a **multi-tenant SaaS platform** for sports facility booking in India.
It follows a **Modular Monolith** architecture: a single deployable Java Spring Boot
application with clearly separated domain modules, extraction-ready for microservices
when scale demands it.

## Guiding Principle: Calendar is King

> Every booking channel — walk-ins, phone calls, app, marketplace, third-party platforms —
> must write to and read from the same PostgreSQL-backed inventory service.
> No channel may confirm a slot it did not lock in the authoritative store.

## Technology Stack

| Layer | Technology | Reason |
|-------|-----------|--------|
| Backend language | Java 21 (LTS) | Type safety, JVM maturity, Spring ecosystem |
| Backend framework | Spring Boot 3.4 | Auto-configuration, production-ready |
| Security framework | Spring Security 6.4 + JJWT 0.12.6 | Stateless authentication, RBAC, HMAC-SHA256 |
| Password hashing | BCrypt (strength 12) | Secure salted password hashing |
| ORM | Spring Data JPA / Hibernate | Declarative persistence, JPQL queries |
| Database migrations | Flyway | Version-controlled, audit-trailed schema changes |
| Primary database | PostgreSQL 16 | ACID, `EXCLUDE USING gist` anti-double-booking constraint |
| Frontend framework | Next.js 14 (App Router) | SSR for SEO, React, TypeScript |
| Styling | Tailwind CSS 3 | Utility-first, consistent design system |
| Containerization | Docker + Docker Compose | Reproducible local dev environment |
| Currency unit | Integer paise (INR) | Zero floating-point representation errors |

---

## Modular Monolith Package Structure

```
com.grydfynd/
├── GrydFyndApplication.java     ← Entry point
├── config/                      ← Cross-cutting config (WebConfig, CORS)
├── common/                      ← Shared exceptions (GlobalExceptionHandler)
│
├── auth/                        ← Phase 2: Authentication & RBAC
│   ├── config/                  ← SecurityConfig, EntryPoint, AccessDeniedHandler
│   ├── controller/              ← AuthController, UserController
│   ├── service/                 ← AuthService, JwtService, RefreshTokenService
│   ├── repository/              ← UserRepository, RefreshSessionRepository
│   ├── entity/                  ← User, RefreshSession
│   ├── dto/                     ← RegisterRequest, LoginRequest, AuthResponse, etc.
│   ├── security/                ← UserPrincipal, JwtAuthenticationFilter
│   └── enums/                   ← RoleType, AccountStatus, MembershipStatus
│
├── tenant/                      ← Phase 2: Multi-Tenancy & Venue Staff
│   ├── controller/              ← TenantController
│   ├── service/                 ← TenantService
│   ├── repository/              ← TenantRepository, TenantMembershipRepository
│   ├── entity/                  ← Tenant, TenantMembership
│   ├── dto/                     ← TenantCreateRequest, TenantResponse, AddStaffRequest
│   └── enums/                   ← TenantStatus
│
├── venue/                       ← Phase 3: Venues, Grounds, Operating Hours & Pricing
│   ├── controller/              ← CatalogController, VenueController, GroundController
│   ├── service/                 ← CatalogService, VenueService, GroundService, OperatingHoursService, PricingRuleService
│   ├── repository/              ← SportRepository, AmenityRepository, VenueRepository, GroundRepository, OperatingHoursRepository, PricingRuleRepository
│   ├── entity/                  ← Sport, Amenity, Venue, Ground, OperatingHours, PricingRule
│   ├── dto/                     ← CreateVenueRequest, VenueResponse, CreateGroundRequest, GroundResponse, OperatingHoursBatchRequest, PricingRuleRequest, etc.
│   └── enums/                   ← VenueStatus, GroundStatus, GroundType, PricingRuleType
│
├── inventory/                   ← Phase 4: Inventory & Availability Engine
│   ├── controller/              ← AvailabilityController, MaintenanceController
│   ├── service/                 ← AvailabilityService, SlotGenerationService, PricingCalculationService, MaintenanceService
│   ├── repository/              ← InventoryReservationRepository, MaintenanceDetailsRepository
│   ├── entity/                  ← InventoryReservation, MaintenanceDetails
│   ├── dto/                     ← GroundAvailabilityResponse, SlotDto, CreateMaintenanceBlockRequest, MaintenanceBlockResponse, etc.
│   └── enums/                   ← ReservationType, ReservationStatus, SlotStatus
│
├── booking/                     ← Phase 5: Booking Engine, Concurrency & Lifecycle
│   ├── controller/              ← BookingController (/api/v1/bookings/**)
│   ├── service/                 ← BookingHoldService, BookingConfirmationService, BookingCancellationService, BookingService, IdempotencyService, ReservationExpiryService
│   ├── scheduler/               ← ReservationExpiryScheduler (periodic hold expiry sweep)
│   ├── repository/              ← BookingDetailsRepository, IdempotencyRecordRepository, ReservationAuditEventRepository
│   ├── entity/                  ← BookingDetails, IdempotencyRecord, ReservationAuditEvent
│   ├── dto/                     ← CreateHoldRequest, CancelBookingRequest, BookingResponse, BookingListResponse
│   ├── exception/               ← SlotUnavailableException, InvalidBookingStateException, IdempotencyConflictException
│   └── enums/                   ← BookingSource, ActorType
│
│ ── COMPLETED & ACTIVE MODULES (M1–M8) ──────────────────────
├── discovery/                   ← Phase 6: Public Customer Marketplace & Discovery
│   ├── controller/              ← DiscoveryController (/api/v1/discovery/**)
│   ├── service/                 ← DiscoveryService (metadata + set-based availability-aware search)
│   ├── repository/              ← VenueDiscoveryRepository (NamedParameterJdbcTemplate + PostGIS + pg_trgm)
│   ├── dto/                     ← VenueSearchRequest, VenueSummaryDto, VenueDetailDto, PublicGroundDto, DiscoveryPageResponse
│   └── enums/                   ← SortMode (RELEVANCE, DISTANCE_ASC, PRICE_ASC, PRICE_DESC, NAME_ASC)
│
├── calendar/                    ← Milestone 7A & 7B: Unified Owner Calendar & Real-Time WebSocket Sync
│   ├── controller/              ← CalendarController (/api/v1/tenants/{tenantId}/calendar/**)
│   ├── service/                 ← CalendarQueryService, CalendarSummaryService
│   ├── repository/              ← CalendarQueryRepository (single-query projection via NamedParameterJdbcTemplate)
│   ├── realtime/                ← M7B/M8 Transactional AFTER_COMMIT events, CalendarNotificationPublisher, STOMP DTOs
│   ├── dto/                     ← CalendarResponse, CalendarEventResponse, CalendarEventDetailResponse, CalendarSummaryResponse, etc.
│   └── enums/                   ← CalendarEventSource
│
├── pos/                         ← Milestone 8: Staff POS & Multi-Channel Assisted Booking Terminal
│   ├── controller/              ← PosController (/api/v1/tenants/{tenantId}/pos/**)
│   ├── service/                 ← AssistedBookingService, PosQueryService
│   └── dto/                     ← CreateAssistedBookingRequest, AssistedBookingResponse, BookingPriceQuoteResponse, PosDailySummaryResponse, etc.
│
├── payment/                     ← Milestone 8: Offline CASH & UPI_OFFLINE Payment Recording (M9 Razorpay-ready)
│   ├── controller/              ← OfflinePaymentController (/api/v1/tenants/{tenantId}/pos/bookings/{bookingId}/payments)
│   ├── service/                 ← OfflinePaymentService
│   ├── repository/              ← PaymentRecordRepository
│   ├── entity/                  ← PaymentRecord
│   ├── dto/                     ← RecordOfflinePaymentRequest, PaymentRecordResponse
│   └── enums/                   ← PaymentMethod, PaymentVerificationType, PaymentRecordStatus, BookingPaymentStatus
│
├── security/websocket/          ← M7B Native WebSocket STOMP auth, topic ACL, WebSocketSessionRegistry (4401/4403)
├── config/WebSocketConfig.java  ← M7B /ws endpoint, explicit allowedOrigins, /topic broker, 10s heartbeats
│
│ ── FUTURE MODULES (M9+) ───────────────────────────────────
├── payment (Razorpay gateway)   ← Phase 9: Payment orders, webhooks, GST invoices, refunds & settlements
└── analytics/                   ← Phase 10: Reporting, ML bridge
```

---

## Entity Relational Hierarchy (Phase 4)

```
Tenants (1)
  └── Venues (1..N)
        ├── Venue Amenities (M..N with Amenities Catalog)
        ├── Operating Hours (1..7 days per venue)
        └── Grounds / Courts (1..N, slot_duration_minutes)
              ├── Sport (M..1 with Sports Catalog)
              ├── Pricing Rules (1..N, integer paise, priority-ranked)
              └── Inventory Reservations (1..N, GiST exclusion [start, end))
```

---

## Concurrency & Anti-Double-Booking Guard (GiST Exclusion)

To enforce "Calendar is King", PostgreSQL level anti-concurrency is achieved via a GiST exclusion constraint on `inventory_reservations`:
```sql
ALTER TABLE inventory_reservations
    ADD CONSTRAINT excl_no_overlapping_reservations
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    )
    WHERE (reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE'));
```
- Half-open interval `[)` allows back-to-back bookings (e.g. 10:00–11:00 and 11:00–12:00) without collision.
- Any concurrent overlapping reservation for the same ground triggers `ERROR 23P01 exclusion_violation` deterministically.
- Non-blocking statuses (`CANCELLED`, `EXPIRED`) do not participate in the constraint index.

---

## Financial Recovery, Refunds, Double-Entry Ledger & Documents Layer (M9A–M9C)

- **Payment & Refund Isolation:** Reservation exclusivity (`inventory_reservations`) stays decoupled from payment collection (`payment_attempts`, `payment_records`), downward offline corrections (`payment_corrections`), cancellation policy snapshots (`booking_cancellation_policy_snapshots`), refund execution (`refund_request_groups`, `refunds`, `refund_audit_events`), late/conflict compensations (`payment_compensations`), and durable lease-based recovery queues (`reconciliation_work`, `reconciliation_cases`).
- **Double-Entry Financial Accounting (`V11`–`V13`):** Operational captures, offline collections, late captures, processed refunds, and payment corrections enqueue durable `financial_posting_events` (`AFTER_COMMIT` `PROPAGATION_REQUIRES_NEW` workers + lease scheduler recovery). `LedgerPostingEngine` enforces balanced double-entry transactions (`DEBIT == CREDIT`), immutable `POSTED` transactions/entries via PostgreSQL deferred triggers, versioned `commission_snapshots`, owner `settlement_accruals` / batch approval (`payout-execution-enabled=false`), and concurrency-safe Apache PDFBox non-tax document generation (`tax-invoicing-enabled=false`).
- See [payment-architecture.md](payment-architecture.md), [refund-architecture.md](refund-architecture.md), [cancellation-policy-engine.md](cancellation-policy-engine.md), [reconciliation-engine.md](reconciliation-engine.md), [financial-ledger.md](financial-ledger.md), [commission-engine.md](commission-engine.md), [settlement-accruals.md](settlement-accruals.md), and [financial-documents.md](financial-documents.md).
