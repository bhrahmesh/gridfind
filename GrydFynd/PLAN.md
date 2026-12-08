# GrydFynd – Complete Implementation Plan

> **Project:** GrydFynd – Smart Turf Booking & Management System
> **Stack:** Java 21 · Spring Boot 3 · Next.js 14 · PostgreSQL 16 · Redis · RabbitMQ · Razorpay
> **Document:** Master blueprint — architecture, database, backend, frontend, security, testing, deployment, roadmap
> **Version:** 1.0 | **Date:** 2026-11-15 | **Status:** Approved — All decisions final

---

## Table of Contents

1. [Executive Summary](#1-executive-summary)
2. [Product Vision & Goals](#2-product-vision--goals)
3. [Market & Competitor Analysis](#3-market--competitor-analysis)
4. [All Architectural Decisions — Final](#4-all-architectural-decisions--final)
5. [Complete Feature Inventory](#5-complete-feature-inventory)
6. [Non-Functional Requirements](#6-non-functional-requirements)
7. [User Roles & Permissions](#7-user-roles--permissions)
8. [System Architecture](#8-system-architecture)
9. [Owner-Authoritative Inventory Model](#9-owner-authoritative-inventory-model)
10. [Booking Engine & Concurrency](#10-booking-engine--concurrency)
11. [25 Failure Scenarios & Recovery](#11-25-failure-scenarios--recovery)
12. [Payment Architecture & State Machine](#12-payment-architecture--state-machine)
13. [Complete Database Schema](#13-complete-database-schema)
14. [ER Diagram](#14-er-diagram)
15. [Spring Boot Backend Architecture](#15-spring-boot-backend-architecture)
16. [Java Code Examples](#16-java-code-examples)
17. [REST API Specification](#17-rest-api-specification)
18. [React Frontend Architecture](#18-react-frontend-architecture)
19. [Security Architecture](#19-security-architecture)
20. [Testing Strategy](#20-testing-strategy)
21. [DevOps & Deployment Architecture](#21-devops--deployment-architecture)
22. [Complete Development Roadmap](#22-complete-development-roadmap)
23. [Risks & Mitigations](#23-risks--mitigations)

---

## 1. Executive Summary

GrydFynd is an **enterprise-grade, multi-tenant SaaS platform** connecting sports facility owners with players across India. It solves the single most painful operational problem in the turf booking industry: **double bookings and stale availability caused by multiple disconnected booking channels** (phone calls, WhatsApp, walk-ins, Playo, Hudle, and owner websites all creating conflicting reservations with no single source of truth).

### The Two Sides of GrydFynd

| Side | Users | Core Value |
|------|-------|-----------|
| **Customer Marketplace** | Players, teams, game hosts | Real-time availability, instant booking, transparent pricing, community features |
| **Owner Management System** | Turf owners, managers, ground staff | Unified calendar, zero double bookings, complete financial visibility, automated GST invoicing |

### The Core Problem Being Solved

```
CURRENT STATE (industry reality):
  Phone booking ────────► Whiteboard (not synced)
  Walk-in ──────────────► Register (not synced)
  Playo booking ────────► Owner manually updates (sometimes forgets) → DOUBLE BOOKING
  WhatsApp booking ─────► Chat message (may be missed) → CONFLICT
  Result: Owner burnout, revenue leakage, customer frustration

GRYDYFYND STATE:
  Every channel ────────► Owner Inventory Engine ────► Single PostgreSQL source of truth
  Result: Zero double bookings, complete audit trail, automated invoicing, real revenue data
```

### Revenue Model

| Stream | Model | Target |
|--------|-------|--------|
| Platform booking commission | 3% of online payment amount | Per transaction |
| Owner SaaS subscription | ₹999/month (Starter), ₹2,999/month (Pro) | Recurring |
| Payment processing margin | Spread on Razorpay | 0.2–0.3% |
| Featured listings | Promoted placement | ₹2,000–₹10,000/month |
| Tournament hosting fee | 5% of entry fee collection | Per event |

---

## 2. Product Vision & Goals

### Vision Statement
> *"Be the operating system for every sports facility in India — from a single box cricket turf in Tambaram to a 12-ground multi-sport complex in Bengaluru."*

### Core Product Principles

1. **Calendar is King** — The unified booking calendar is the heart. Every feature feeds into it or reads from it.
2. **Owner Adoption First** — If staff do not enter walk-in bookings into GrydFynd, availability data is stale and the platform fails. The staff interface must be faster than a WhatsApp message (≤3 taps to create a walk-in booking).
3. **Correctness Over Speed** — A booking confirmed is a promise made. The system must never confirm a double booking, even under extreme concurrency.
4. **Graceful Degradation** — If Redis goes down, bookings still work (via DB locking). If the AI service is down, everything else continues. If WhatsApp API fails, the booking is still confirmed.
5. **Financial Accountability** — Every rupee is traceable. Every action is auditable. No silent overwrites of financial records.

### Success Metrics (MVP Launch Criteria)

| Metric | Target |
|--------|--------|
| Double bookings in production | 0 (absolute) |
| Availability check API latency | < 300ms p95 |
| Booking hold creation latency | < 500ms p95 |
| System uptime | ≥ 99.5% |
| Staff walk-in booking time | ≤ 3 steps, < 30 seconds |
| Webhook processing latency | < 2 seconds end-to-end |
| Invoice generation | Within 10 seconds of booking confirmation |

---

## 3. Market & Competitor Analysis

### Competitive Landscape

| Feature | Playo | Hudle | TurfTown | KheloMore | Kredam | **GrydFynd** |
|---------|-------|-------|----------|-----------|--------|--------------|
| Venue Discovery | ✅ Strong | ✅ Good | ✅ | ✅ | ❌ | ✅ |
| Online Booking | ✅ | ✅ | ✅ | ✅ | ❌ | ✅ |
| **Unified Calendar (Online + Walk-in + Phone)** | ❌ | ❌ | ❌ | ❌ | ⚠️ Partial | ✅ **USP** |
| Real-time Availability Accuracy | ⚠️ Stale | ⚠️ Stale | ⚠️ | ⚠️ | ✅ | ✅ |
| Owner Financial Dashboard | ⚠️ Basic | ⚠️ Basic | ❌ | ❌ | ⚠️ | ✅ |
| GST-compliant Invoicing | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| Multi-channel Sync | ❌ | ❌ | ❌ | ❌ | ✅ | ✅ |
| Equipment Inventory | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| Tournament Management | ❌ | ❌ | ❌ | ⚠️ | ❌ | ✅ (Phase 3) |
| Split Payments | ❌ | ✅ | ✅ | ❌ | ❌ | ✅ (Phase 2) |
| AI Owner Assistant | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ (Phase 3) |
| Zero-commission direct booking | ❌ | ❌ | ❌ | ❌ | ✅ | ✅ |

### Key Market Gaps GrydFynd Fills

1. **No competitor has solved the unified online + walk-in + phone calendar** — this is the #1 unaddressed pain point
2. **No competitor offers GST-compliant automated invoicing** — owners handle this manually in spreadsheets
3. **Equipment inventory linked to bookings** — zero competitors offer this
4. **Financial accountability with immutable audit trail** — owners have no visibility into staff cash handling
5. **Zero-commission direct booking path** — growing trend of owners wanting to escape aggregator commissions

### India-Specific Requirements

| Requirement | Detail |
|------------|--------|
| **GST** | 18% on sports facility rental (SAC 9996); mandatory if owner turnover > ₹20L/year; invoice needs GSTIN, SAC code, CGST+SGST breakup |
| **UPI** | Dominant payment method (>70% digital payments); via Razorpay (UPI Collect, Intent, QR); transaction status can be PENDING — polling fallback required |
| **WhatsApp** | Meta BSP (Wati/Interakt); pre-approved templates for each language; per-conversation billing |
| **Language** | English at launch; Tamil Phase 2; Hindi Phase 3; react-i18next frontend, Spring MessageSource backend |
| **Data residency** | AWS ap-south-1 (Mumbai) — DPDP Act compliance |

---

## 4. All Architectural Decisions — Final

All decisions below are final. No further approval gates.

| ID | Decision | Choice | Rationale |
|----|---------|--------|-----------|
| D01 | Primary database | **PostgreSQL 16** | EXCLUDE USING gist for overlap prevention; PostGIS for proximity; partial indexes; JSONB audit logs |
| D02 | Architecture style | **Modular Monolith** → extraction-ready | Small team; transaction atomicity; faster to market; modules designed for future extraction |
| D03 | Frontend | **Next.js 14 App Router** | React SPA cannot be crawled by Google; SSR mandatory for venue SEO pages |
| D04 | Payment gateway | **Razorpay** (primary) + Cashfree (standby) | Best Indian docs; Route for marketplace splits; abstraction layer enables switching |
| D05 | Cache/coordination | **Redis** — optimization only, never source of truth | Redis DOWN must not stop bookings; fallback to DB pessimistic lock |
| D06 | Message queue | **RabbitMQ** Phase 1; Kafka upgrade path designed | Sufficient throughput; simpler ops; notification/invoice modules already decoupled |
| D07 | Commission model | **Hybrid: 3% online + ₹999/month subscription** | Reduces owner resistance; builds recurring revenue |
| D08 | Advance payment | **Configurable per owner, default 100% advance** | Reduces no-shows; flexible for owner preference |
| D09 | Walk-in payment | **Both: cash recording AND Razorpay UPI link** | Staff chooses based on situation |
| D10 | Platform role | **Full marketplace + owner management tool** | Required for SEO, network effects, and player acquisition |
| D11 | Open Games | **Phase 2** (after booking engine proven stable) | Calendar must be stable before adding game join complexity |
| D12 | Tournament/Academy | **Phase 3** | Depends on Phase 2 calendar reliability |
| D13 | Language at launch | **English only** (i18n framework in place) | Faster MVP; Tamil added Phase 2 |
| D14 | Mobile strategy | **PWA first**, React Native Phase 3 | 6-month faster time to market |
| D15 | WhatsApp chatbot | **Informational + booking link** Phase 1; full booking Phase 2 | Simpler; avoids Meta template approval bottleneck |
| D16 | Owner KYC | **GST certificate OR (PAN + Aadhaar + bank)** | Required before first payout |
| D17 | Invoice numbering | **Yearly reset per tenant** `GF-{CODE}-{YEAR}-{SEQ}` | GST-compliant; human-readable |
| D18 | Soft delete | **Yes** — deleted_at timestamp; personal data anonymized after 30 days | DPDP Act compliance |
| D19 | Redis key structure | **Per-slot**: `avail:ground:{id}:{date}:{HHmm}` | Fine-grained cache invalidation |
| D20 | Financial amounts | **Integer paise** (₹100.50 = 10050) — no floating point | Zero calculation errors |
| D21 | Public entity IDs | **UUID v4** — no sequential integers | Prevents ID enumeration attacks |
| D22 | Audit log | **Append-only** — INSERT only, no UPDATE or DELETE ever | Financial law + accountability |
| D23 | Python ML service | **Advisory microservice only** — never in booking/payment critical path | Graceful degradation; Java handles all core operations |
| D24 | Deployment target | **AWS ap-south-1 (Mumbai)** | Indian data residency; low latency |
| D25 | DB connection pooling | **PgBouncer** in transaction mode | Handles burst concurrency without exhausting PostgreSQL connections |

---

## 5. Complete Feature Inventory

### Module A: User Management & Authentication

| Feature | Priority | Phase |
|---------|----------|-------|
| Email + password registration | P0 | MVP |
| Mobile OTP login/registration (MSG91) | P0 | MVP |
| Google OAuth 2.0 | P1 | MVP |
| JWT authentication with refresh token rotation | P0 | MVP |
| Role-based access control (9 roles) | P0 | MVP |
| Multi-tenant permission isolation | P0 | MVP |
| User profile (name, photo, phone, language) | P0 | MVP |
| Email & phone verification | P0 | MVP |
| Password reset via email | P0 | MVP |
| Session management & active device list | P1 | MVP |
| Force logout all devices | P1 | MVP |
| Account suspension (admin action) | P0 | MVP |
| Soft account deletion (DPDP Act) | P1 | MVP |
| Privacy & marketing consent management | P1 | MVP |
| Staff sub-accounts under venue tenant | P0 | MVP |
| No-show count tracking | P1 | MVP |

### Module B: Venue Discovery & Search

| Feature | Priority | Phase |
|---------|----------|-------|
| Full-text venue search | P0 | MVP |
| GPS-based nearby venue discovery (PostGIS) | P0 | MVP |
| Filter: sport, date+time, price, facilities | P0 | MVP |
| Map view (Google Maps JS API) | P1 | MVP |
| Venue photo gallery (S3) | P0 | MVP |
| Venue video tour | P2 | Phase 2 |
| Ground dimensions & surface details | P1 | MVP |
| Facilities checklist (lights, parking, washrooms, changing rooms) | P1 | MVP |
| Equipment availability display | P1 | MVP |
| Ratings & reviews (booking-verified only) | P1 | MVP |
| Verified venue badge (admin-assigned) | P1 | MVP |
| Venue comparison (up to 3) | P2 | Phase 2 |
| Favourite venues | P1 | MVP |
| Recently viewed venues | P2 | Phase 2 |
| SEO-friendly public venue pages (SSR) | P0 | MVP |
| City + sport landing pages (programmatic SEO) | P1 | MVP |
| OpenGraph + Schema.org structured data | P1 | MVP |

### Module C: Centralized Booking Calendar

| Feature | Priority | Phase |
|---------|----------|-------|
| Unified inventory (single source of truth) | P0 | MVP |
| Online booking (player self-service) | P0 | MVP |
| Walk-in booking (staff ≤3 taps) | P0 | MVP |
| Phone booking entry (staff) | P0 | MVP |
| Owner-created booking | P0 | MVP |
| WhatsApp booking (staff-assisted entry) | P0 | MVP |
| External marketplace booking (manual entry) | P1 | MVP |
| External marketplace booking (API adapter) | P2 | Phase 2 |
| Maintenance block / ground closure | P0 | MVP |
| Recurring booking (academy/team weekly) | P1 | Phase 2 |
| Daily / weekly / monthly calendar views | P0 | MVP |
| Multi-ground simultaneous view | P0 | MVP |
| Color-coded status (HELD/CONFIRMED/CANCELLED/MAINTENANCE) | P0 | MVP |
| Payment status on calendar | P0 | MVP |
| Booking source tag (ONLINE/WALK-IN/PLAYO) | P0 | MVP |
| Real-time WebSocket calendar updates | P0 | MVP |
| Conflict detection | P0 | MVP |
| 10-minute hold with countdown timer | P0 | MVP |
| Hold expiry & slot release | P0 | MVP |
| Waitlist management | P1 | Phase 2 |
| Rescheduling workflow | P1 | MVP |
| Cancellation workflow | P0 | MVP |
| Booking history & audit | P0 | MVP |
| Integration adapter framework (pluggable) | P0 | MVP |
| Staff activity tracking on calendar | P1 | MVP |

### Module D: Payment Management

| Feature | Priority | Phase |
|---------|----------|-------|
| Razorpay payment order creation | P0 | MVP |
| UPI (Collect, Intent, QR) | P0 | MVP |
| Card (debit/credit) | P0 | MVP |
| Net banking | P1 | MVP |
| Advance (token) payment | P0 | MVP |
| Full payment at booking | P0 | MVP |
| Outstanding balance tracking + collection | P0 | MVP |
| Razorpay webhook (idempotent) | P0 | MVP |
| Webhook HMAC-SHA256 signature verification | P0 | MVP |
| Cash payment recording by staff | P0 | MVP |
| Manual offline UPI recording | P0 | MVP |
| Refund calculation per cancellation policy | P0 | MVP |
| Razorpay refund API | P0 | MVP |
| Platform commission deduction | P0 | MVP |
| Owner settlement calculation | P0 | MVP |
| GST calculation (18% applicable) | P0 | MVP |
| Payment reconciliation (daily vs gateway ledger) | P0 | MVP |
| Orphaned payment recovery workflow | P0 | MVP |
| Duplicate payment prevention (idempotency) | P0 | MVP |
| Split payment across team members | P2 | Phase 2 |
| Payment history per booking | P0 | MVP |
| Payment dashboard for owners | P1 | MVP |

### Module E: Invoice & Accounting

| Feature | Priority | Phase |
|---------|----------|-------|
| Auto invoice generation on confirmation | P0 | MVP |
| GST-compliant sequential numbering | P0 | MVP |
| Advance payment receipt | P0 | MVP |
| Final tax invoice | P0 | MVP |
| Credit note (refund) | P0 | MVP |
| Async PDF generation (iText/PDFBox) | P0 | MVP |
| Invoice email delivery | P0 | MVP |
| WhatsApp PDF sharing | P1 | Phase 2 |
| Invoice download (player portal) | P0 | MVP |
| Duplicate invoice prevention | P0 | MVP |
| Immutable audit trail | P0 | MVP |
| Owner financial reports (daily/monthly) | P1 | MVP |
| Outstanding balance report | P1 | MVP |

### Module F: Membership & Subscriptions

| Feature | Priority | Phase |
|---------|----------|-------|
| Membership plan configuration (owner) | P1 | Phase 2 |
| Player membership purchase | P1 | Phase 2 |
| Discount application at checkout | P1 | Phase 2 |
| Booking credits (atomic deduction, no double-spend) | P1 | Phase 2 |
| Membership expiry tracking | P1 | Phase 2 |
| Auto-renewal (Razorpay mandate) | P2 | Phase 2 |
| Membership cancellation | P1 | Phase 2 |

### Module G: Equipment Management

| Feature | Priority | Phase |
|---------|----------|-------|
| Equipment catalog per venue | P1 | Phase 2 |
| Atomic stock quantity tracking | P1 | Phase 2 |
| Equipment reservation linked to booking | P1 | Phase 2 |
| Return tracking | P1 | Phase 2 |
| Damage recording | P1 | Phase 2 |
| Low-stock alerts | P2 | Phase 2 |

### Module H: Open Games (Phase 2)

| Feature | Priority | Phase |
|---------|----------|-------|
| Host creates Open Game (linked to real booking) | P1 | Phase 2 |
| Guaranteed Game vs Fill-to-Confirm Game | P1 | Phase 2 |
| Individual/pair/group join | P1 | Phase 2 |
| Host approval or auto-approval | P1 | Phase 2 |
| Waitlist with auto-promotion | P1 | Phase 2 |
| Withdrawal + replacement workflow | P1 | Phase 2 |
| QR check-in for participants | P1 | Phase 2 |
| Concurrent spot request handling | P0 | Phase 2 |

### Module I: SEO & Marketing

| Feature | Priority | Phase |
|---------|----------|-------|
| SEO URL structure `/venues/{city}/{sport}/{slug}` | P0 | MVP |
| Dynamic meta title + description (SSR) | P0 | MVP |
| Canonical URLs | P0 | MVP |
| XML sitemap (auto-generated) | P1 | MVP |
| robots.txt | P0 | MVP |
| Schema.org SportsActivityLocation | P1 | MVP |
| OpenGraph + Twitter Card | P1 | MVP |
| City + sport landing pages | P1 | MVP |
| Google Search Console support | P1 | MVP |
| Coupon system (FLAT/PERCENT codes) | P1 | Phase 2 |
| Referral reward system | P2 | Phase 2 |
| Abandoned booking recovery (email/SMS) | P2 | Phase 2 |
| Peak-hour demand analytics | P1 | Phase 2 |
| WhatsApp marketing (opt-in consent) | P2 | Phase 2 |

### Module J: Notifications

| Feature | Priority | Phase |
|---------|----------|-------|
| Booking confirmation (SMS + email) | P0 | MVP |
| Payment receipt | P0 | MVP |
| Hold expiry warning | P0 | MVP |
| Cancellation notification | P0 | MVP |
| Refund status updates | P0 | MVP |
| Upcoming booking reminder (24h + 2h) | P0 | MVP |
| Outstanding balance reminder | P1 | MVP |
| Membership expiry reminder | P1 | Phase 2 |
| WhatsApp notifications (approved templates) | P1 | MVP |
| Push notifications (FCM) | P1 | Phase 2 |
| Transactional Outbox pattern (never lose an event) | P0 | MVP |

### Module K: Platform Administration

| Feature | Priority | Phase |
|---------|----------|-------|
| Owner & venue verification workflow | P0 | MVP |
| Customer account management | P0 | MVP |
| Platform commission configuration | P0 | MVP |
| Settlement monitoring & payout approval | P0 | MVP |
| Refund & dispute resolution | P0 | MVP |
| Integration health monitoring | P1 | MVP |
| Audit log access | P0 | MVP |
| System health dashboard | P1 | MVP |

### Module L: Additional Features

| Feature | Priority | Phase |
|---------|----------|-------|
| QR digital booking pass | P1 | MVP |
| QR check-in at venue | P1 | MVP |
| No-show detection & tracking | P1 | MVP |
| Dynamic pricing (rule-based, Java) | P2 | Phase 2 |
| Multi-location owner management | P0 | MVP |
| Staff attendance & shift tracking | P2 | Phase 2 |
| Owner expense management | P2 | Phase 2 |
| Profit & Loss reports | P2 | Phase 2 |
| Customer segmentation | P2 | Phase 2 |
| Fraud detection (duplicate accounts, fake reviews) | P2 | Phase 2 |
| Dispute management workflow | P2 | Phase 2 |
| Support ticket system | P2 | MVP |
| Multi-language (i18n framework in place) | P1 | Phase 2 |
| Offline-friendly staff PWA | P2 | Phase 2 |
| AI owner analytics assistant (Java + SQL) | P2 | Phase 2 |
| Demand forecasting (Python ML microservice) | P3 | Phase 3 |
| Player chatbot (LLM + Java API) | P2 | Phase 3 |

---

## 6. Non-Functional Requirements

| Category | Requirement | Target |
|----------|------------|--------|
| Availability | System uptime | 99.5% MVP; 99.9% at scale |
| **Concurrency** | **Same-slot double booking** | **0 — absolute invariant** |
| Latency | Availability check API | < 300ms p95 |
| Latency | Booking hold creation | < 500ms p95 |
| Latency | Webhook end-to-end | < 2 seconds |
| Latency | Calendar page load (100 bookings) | < 1 second |
| Throughput | Concurrent users (MVP) | 500 |
| Throughput | Concurrent users (scale target) | 10,000 |
| Financial | Amount calculation error | 0 (integer paise only) |
| Security | Cross-tenant data access | Never, under any circumstance |
| Auditability | Financial record retention | 7 years (GST requirement) |
| Personal data | Deletion/anonymization | 30 days after deletion request (DPDP Act) |
| Recovery | RTO (recovery time objective) | < 1 hour |
| Recovery | RPO (recovery point objective) | < 15 minutes |
| Staff UX | Walk-in booking steps | ≤ 3 taps, < 30 seconds |
| Mobile | Staff UI minimum device | Mid-range Android on 4G |

---

## 7. User Roles & Permissions

### The 9 Roles

```
PLATFORM_ADMIN       → Full access to everything across all tenants
FINANCE_MANAGER      → Cross-tenant financial reports and settlement management
VENUE_OWNER          → Full access to own venue(s) and all data within them
VENUE_MANAGER        → Operational access; cannot change pricing, settings, or view financials
GROUND_STAFF         → Create walk-in bookings; view own ground calendar; no financials
ACADEMY_MANAGER      → Academy module + booking creation for sessions
TOURNAMENT_ORGANIZER → Tournament module + booking creation for fixtures
TEAM_CAPTAIN         → Team management + group booking on behalf of team
CUSTOMER             → Self-service booking, profile, community features
```

### Permissions Matrix

| Permission | PLATFORM_ADMIN | FINANCE_MGR | VENUE_OWNER | VENUE_MGR | GROUND_STAFF | ACAD_MGR | TOURN_ORG | CAPTAIN | CUSTOMER |
|-----------|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| Create online booking | ✅ | ❌ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Create walk-in booking | ✅ | ❌ | ✅ | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ |
| Cancel any booking | ✅ | ❌ | ✅ | ⚠️ own | ❌ | ❌ | ❌ | ❌ | ⚠️ own |
| View own financials | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ⚠️ own |
| Process refunds | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Manage venues/grounds | ✅ | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Manage staff accounts | ✅ | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Change pricing | ✅ | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Block maintenance | ✅ | ❌ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ |
| View audit logs | ✅ | ✅ | ⚠️ own | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Platform admin | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Cross-tenant reports | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |

> ⚠️ = limited to own records / own tenant only


---

## 8. System Architecture

### High-Level Architecture Diagram

```
┌─────────────────────────── BOOKING CHANNELS ───────────────────────────┐
│  GrydFynd     Owner      Staff        Walk-in /    External            │
│  Marketplace  Website    Dashboard    Phone/WA     Platforms            │
└──────────────────────────────┬─────────────────────────────────────────┘
                               │ HTTPS
                     ┌─────────▼──────────┐
                     │   Cloudflare CDN   │  DDoS · Static assets · SSL
                     └─────────┬──────────┘
                               │
                     ┌─────────▼──────────┐
                     │   Nginx (2 nodes)  │  Load balancing · Rate limiting
                     └────┬──────────┬───┘
                          │          │
            ┌─────────────▼──┐  ┌────▼──────────────┐
            │  Next.js App   │  │  Spring Boot API   │
            │  (2 instances) │  │  (2 instances)     │
            │  SSR · ISR     │  │  Modular Monolith  │
            └────────────────┘  └────────┬───────────┘
                                         │
              ┌──────────────────────────┼──────────────────────────┐
              │                          │                          │
     ┌────────▼────────┐      ┌──────────▼──────┐      ┌──────────▼──────┐
     │   PostgreSQL 16 │      │  Redis Cluster  │      │   RabbitMQ      │
     │   (Primary)     │      │  (3 nodes)      │      │   (2 nodes)     │
     │   PostGIS       │      │  Locks · Cache  │      │   Notifications │
     │   btree_gist    │◄─────│  Rate limiting  │      │   Invoices      │
     └────────┬────────┘      └─────────────────┘      └──────────┬──────┘
              │                                                     │
     ┌────────▼────────┐                                  ┌────────▼──────┐
     │  PG Read Replica│                                  │  Workers      │
     │  (analytics)    │                                  │  Spring Batch │
     └─────────────────┘                                  └───────────────┘

External: Razorpay · MSG91 · AWS SES · Wati (WhatsApp) · Google Maps · S3
Optional: Python ML Service (demand forecast, recommendations — advisory only)
```

### Spring Boot Module Architecture

```
com.grydyfynd
├── auth          JWT · OTP · OAuth · RBAC · Sessions
├── tenant        Owner accounts · KYC · Config · Staff
├── venue         Venues · Grounds · Sports · Hours · Photos
├── inventory     Slot config · Pricing · Availability engine
├── booking       Hold lifecycle · State machine · Confirmation · Calendar
├── payment       Razorpay · Webhooks · Refunds · Reconciliation
├── invoice       Generation · PDF · Numbering · GST · Delivery
├── financial     Ledger · Commissions · Settlements · Reports
├── membership    Plans · Subscriptions · Credits
├── equipment     Catalog · Reservations · Returns
├── opengame      Games · Participants · Waitlist · Roster (Phase 2)
├── notification  Templates · Email · SMS · WhatsApp · Outbox
├── integration   Adapters · External sync · Reconciliation
├── analytics     Dashboard queries · Reports (Java + SQL)
├── admin         Platform ops · Verification · Monitoring
├── audit         Append-only logger · Financial trail
└── common        Exceptions · Response wrapper · Utils · Constants
```

---

## 9. Owner-Authoritative Inventory Model

### The Fundamental Rule

> **No booking channel may confirm a slot without first atomically acquiring it from the owner's PostgreSQL-backed inventory engine. No exceptions. No cache-confirmed bookings.**

### Why This Is Critical

Without it, concurrent requests from different channels (Playo API + walk-in staff entry) can both "see" a slot as available from their caches and both confirm — producing a double booking that the owner must resolve manually, refund one customer, and explain to both.

### The Three-Layer Concurrency Defense

```
Layer 1: Redis SETNX (fast path)
  SET lock:ground:{id}:{date}:{HHmm} {userId} NX EX 600
  → Acquired: proceed to DB
  → Not acquired: 409 immediately (< 10ms response)
  → Redis DOWN: fall through to Layer 2

Layer 2: PostgreSQL SELECT FOR UPDATE (serialization)
  BEGIN;
  SELECT * FROM booking_holds WHERE ground_id=? ... FOR UPDATE;
  → Serializes concurrent DB transactions
  → One thread holds the row lock; others wait or timeout

Layer 3: PostgreSQL EXCLUDE USING gist (mathematical guarantee)
  EXCLUDE USING gist (
    ground_id WITH =,
    tstzrange(start_time, end_time, '[)') WITH &&
  ) WHERE (status = 'HELD')
  → If a bug in layers 1+2 allows two threads through,
    the DB constraint fires and one INSERT fails with PSQLException
  → Completely prevents overlapping holds at the database level
```

### How All Channels Use One Inventory

```
GrydFynd Marketplace ──────────────────────────────────► BookingHoldService
Owner Website ──────────────────────────────────────────► BookingHoldService
Staff Dashboard (walk-in / phone / WhatsApp) ───────────► BookingHoldService
External Platform (Playo API, if available) ────────────► IntegrationAdapter ─► BookingHoldService
External Platform (no API — manual staff entry) ────────► StaffBookingController ► BookingHoldService
Academy Recurring Reservation ──────────────────────────► RecurringBookingService ► BookingHoldService
Tournament Ground Allocation ───────────────────────────► TournamentService ─────► BookingHoldService
                                                                │
                                                                ▼
                                                    PostgreSQL (EXCLUDE constraint)
                                                       Single Source of Truth
```

### Availability Display vs Booking Confirmation

```
DISPLAY (cached, fast, approximate):
  Redis cache: slot status per ground per date, refreshed every 60s
  Used for: search results, slot grid on venue page
  Risk: May show "available" for a slot booked 30s ago
  Acceptable: We only display; we never confirm from cache

BOOKING (real-time, authoritative, from DB):
  Customer clicks "Book Now" → Redis lock attempt → DB transaction → exclusion constraint check
  If slot was taken in those 30s → 409 response with clear message
  Customer is NOT charged; slot was not confirmed
  UI message: "This slot was just taken. Please choose another."
```

### Handling External Platforms Without APIs

```
External Platform (no API available):
  Owner / staff receives booking notification (email/SMS from Playo)
  Staff opens GrydFynd Staff Dashboard
  Creates booking: source=PLAYO_MANUAL, external_ref="PLAYO-12345"
  BookingHoldService runs same conflict check as any other booking
  If conflict: 409 with conflict details shown to staff
  If success: Unified calendar updated; slot blocked from all channels

Reconciliation (nightly):
  Staff runs reconciliation report
  Compares GrydFynd records vs external platform's settlement report
  Flags discrepancies for manual review
```

---

## 10. Booking Engine & Concurrency

### Booking State Machine

```
SLOT AVAILABLE
     │
     ▼ POST /bookings/holds (Redis SETNX + DB INSERT + exclusion constraint)
 ┌──HELD──────────────────────────────────────────────────────────┐
 │  10-minute countdown                                            │
 │                                                                 │
 │  ──► EXPIRED: timer fires, no payment → slot returns AVAILABLE │
 │  ──► RELEASED: customer abandons → slot returns AVAILABLE      │
 └──────────────────────────────────────────────────────────────-─┘
     │ POST /payments/initiate (Razorpay order created)
     ▼
 PAYMENT_PENDING
     │
     ├──► RELEASED: payment.failed webhook → slot returns AVAILABLE
     │
     ▼ payment.captured webhook (HMAC verified, idempotent)
 CONFIRMING
     │ DB transaction: INSERT bookings, UPDATE booking_holds=CONSUMED
     │ Exclusion constraint check on bookings table
     ├──► CONFLICT_REFUND: exclusion constraint fires → full auto-refund
     │
     ▼ COMMIT success
 CONFIRMED ──────────────────────────────────────────────────────┐
     │                                                            │
     ├──► COMPLETED: booking date passes                         │
     │                                                            │
     ├──► CANCELLING ──► CANCELLED (refund per policy)           │
     │                        │                                  │
     └────────────────────────┴──► Slot returns AVAILABLE ───────┘
```

### Java Service — Atomic Hold Acquisition

```java
@Service
@Transactional
public class BookingHoldService {

    private final RedisTemplate<String, String> redis;
    private final BookingHoldRepository holdRepository;
    private final AvailabilityService availabilityService;
    private final AuditLogService auditLogService;

    public BookingHoldResponse acquireHold(HoldRequest request) {
        String lockKey = buildLockKey(request.getGroundId(), request.getStartTime());
        String lockValue = request.getUserId().toString();
        boolean redisLockAcquired = false;

        try {
            // Layer 1: Redis fast path
            redisLockAcquired = Boolean.TRUE.equals(
                redis.opsForValue().setIfAbsent(lockKey, lockValue,
                    Duration.ofMinutes(10))
            );

            if (!redisLockAcquired) {
                // Another thread holds the Redis lock
                throw new SlotNotAvailableException("Slot is currently being reserved");
            }
        } catch (RedisException e) {
            // Redis DOWN — fall through to DB locking (Layer 2+3 still protect us)
            log.warn("Redis unavailable for booking lock — proceeding with DB-only locking");
        }

        // Layers 2+3: DB transaction + SELECT FOR UPDATE + exclusion constraint
        return transactionTemplate.execute(status -> {
            // Idempotency check
            Optional<BookingHold> existing = holdRepository
                .findByIdempotencyKey(request.getIdempotencyKey());
            if (existing.isPresent()) {
                return holdMapper.toResponse(existing.get()); // Safe replay
            }

            // Verify no conflicts (application-level check before DB constraint)
            availabilityService.assertNoConflict(
                request.getGroundId(), request.getStartTime(), request.getEndTime()
            );

            // Calculate price snapshot
            PriceSnapshot price = pricingService.calculatePrice(request);

            // INSERT — exclusion constraint fires here if there's truly a conflict
            BookingHold hold = BookingHold.builder()
                .tenantId(request.getTenantId())
                .groundId(request.getGroundId())
                .userId(request.getUserId())
                .startTime(request.getStartTime())
                .endTime(request.getEndTime())
                .status(HoldStatus.HELD)
                .expiresAt(Instant.now().plus(10, MINUTES))
                .totalAmount(price.getTotalAmount())
                .advanceAmount(price.getAdvanceAmount())
                .idempotencyKey(request.getIdempotencyKey())
                .channelId(request.getChannelId())
                .createdBy(request.getCreatedBy())
                .build();

            BookingHold saved = holdRepository.save(hold);

            // Publish via outbox (atomic with this transaction)
            outboxService.publish("booking_hold.created", saved.getId(), hold);

            auditLogService.log(HOLD_CREATED, saved);

            return holdMapper.toResponse(saved);
        });
    }

    private String buildLockKey(UUID groundId, Instant startTime) {
        LocalDateTime ldt = startTime.atZone(ZoneId.of("Asia/Kolkata")).toLocalDateTime();
        return String.format("lock:ground:%s:%s:%s",
            groundId,
            ldt.toLocalDate(),
            ldt.toLocalTime().format(DateTimeFormatter.ofPattern("HHmm"))
        );
    }
}
```

### Hold Expiry Scheduler

```java
@Component
public class HoldExpiryScheduler {

    @Scheduled(fixedDelay = 60_000) // Every 60 seconds
    @Transactional
    public void expireHolds() {
        List<BookingHold> expired = holdRepository
            .findExpiredHolds(Instant.now()); // status=HELD AND expires_at < NOW()

        for (BookingHold hold : expired) {
            // CRITICAL: Never expire if a payment is in PENDING state
            Optional<PaymentOrder> pendingPayment = paymentOrderRepository
                .findByHoldIdAndStatus(hold.getId(), PaymentOrderStatus.PENDING);

            if (pendingPayment.isPresent()) {
                // Verify with Razorpay before releasing
                PaymentStatus gatewayStatus = razorpayService
                    .fetchPaymentStatus(pendingPayment.get().getGatewayOrderId());

                if (gatewayStatus == PaymentStatus.CAPTURED) {
                    // Payment succeeded — do NOT expire; trigger confirmation
                    bookingConfirmationService.confirmFromLatePayment(hold, pendingPayment.get());
                    continue;
                } else if (gatewayStatus == PaymentStatus.PENDING) {
                    // Still pending — extend hold by 5 minutes
                    hold.setExpiresAt(Instant.now().plus(5, MINUTES));
                    holdRepository.save(hold);
                    continue;
                }
                // FAILED — fall through to expiry
            }

            hold.setStatus(HoldStatus.EXPIRED);
            hold.setReleasedAt(Instant.now());
            holdRepository.save(hold);

            // Release Redis lock
            redisTemplate.delete(buildLockKey(hold.getGroundId(), hold.getStartTime()));

            // Notify customer (async via RabbitMQ)
            outboxService.publish("booking_hold.expired", hold.getId(), hold);

            auditLogService.log(HOLD_EXPIRED, hold);
        }
    }
}
```

---

## 11. 25 Failure Scenarios & Recovery

| # | Scenario | Detection | Handler | DB Change | Refund? | Customer Notified? | Ops Alert? |
|---|---------|-----------|---------|-----------|---------|-------------------|-----------|
| 1 | Hold created, no payment | Scheduler: `expires_at < NOW()` | `HoldExpiryScheduler` | `holds.status = EXPIRED` | No | Optional | No |
| 2 | Hold expires during payment processing | Scheduler finds PENDING payment order | Verify gateway before expiring; extend 5 min | `holds.expires_at += 5min` | No | ✅ Extension msg | No |
| 3 | Payment OK, booking confirm fails | Razorpay retries webhook | `WebhookProcessor` idempotency replay | Re-attempt INSERT | No | After confirm | No |
| 4 | Payment after hold expires | Webhook on expired hold | Attempt safe reacquisition; if fails → refund | Insert booking OR mark CONFLICT_REFUND | Full auto-refund | ✅ Apology + refund | ✅ HIGH |
| 5 | Slot taken after hold expires | Scenario 4 path | Same as #4 | — | Full | ✅ | ✅ |
| 6 | Duplicate Razorpay webhooks | `unique(gateway_payment_id, event_type)` | `ON CONFLICT DO NOTHING` → return 200 | None | No | No (already sent) | No |
| 7 | Webhooks out of order | Contradictory state detected | Verify via Razorpay API; trust API over webhook order | Correct final state | Depends | Correct msg | No |
| 8 | Gateway slow (45s response) | Frontend timeout | Show spinner; poll `GET /holds/{id}/status`; confirm only after webhook | No change until webhook | No | ✅ "Verifying" | No |
| 9 | Gateway temporarily unavailable | 503 from Razorpay | Keep hold; return error; customer retries | Hold kept | No | ✅ Retry msg | No |
| 10 | Refund processing fails | `refund_requests.status = FAILED` after 3 attempts | DLQ → manual review queue → ops alert | `refunds.status = MANUAL_REVIEW` | Pending ops | ✅ Timeline msg | ✅ |
| 11 | Duplicate payment | Second gateway_payment_id on same booking | Auto-refund second payment immediately | Insert refund record | Duplicate amount | ✅ | ✅ |
| 12 | PostgreSQL DOWN | Spring Boot health actuator | Circuit breaker (Resilience4j) → 503 | None | No | 503 response | ✅ CRITICAL |
| 13 | Redis DOWN | RedisException caught | Fall through to DB pessimistic locking | No change | No | No visible impact | ✅ |
| 14 | Server restart with active holds | Spring `@ApplicationStartup` | Reconcile expired holds; re-set Redis TTLs | Expire truly-expired holds | No | No | No |
| 15 | Two staff book same slot simultaneously | Redis SETNX + exclusion constraint | One succeeds; other gets 409 | One HELD record | No | Staff B: 409 msg | No |
| 16 | External platform sends delayed booking | IntegrationAdapter conflict check | Conflict recorded; ops alert; manual resolution | `external_booking_references.sync_status = CONFLICT` | Depends | ✅ Conflict alert | ✅ |
| 17 | External integration unavailable | IntegrationAdapter circuit breaker | Switch to DEGRADED mode; manual entry mode | `integrations.status = DEGRADED` | No | Owner: manual mode | ✅ |
| 18 | Owner blocks ground with existing reservations | Conflict check in `MaintenanceService` | Show conflicting bookings; require explicit confirm + bulk cancel | Maintenance block + cancel all | Full for each | ✅ Each customer | No |
| 19 | Venue cancels booking (rain/damage) | Owner bulk cancel action | `BulkCancellationService` | All bookings CANCELLED; refunds initiated | Full (force majeure) | ✅ + alternatives | No |
| 20 | Invoice generation fails | PDF generation exception | Booking already CONFIRMED; invoice retried via DLQ | Outbox event retried | No | Booking confirm sent | ✅ |
| 21 | Player withdraws from Open Game | `OpenGameService.withdraw()` | Waitlist auto-promotion | `participants.status = WITHDRAWN` | Per policy | ✅ Both player + waitlist | No |
| 22 | Multiple groups request last Open Game spots | Redis lock + DB `FOR UPDATE` | One succeeds; others → waitlist | Atomic `spots_available` decrement | No | Outcome notified | No |
| 23 | Equipment simultaneous requests | DB `UPDATE equipment SET qty -= N WHERE qty >= N` | Atomic update; 0 rows = unavailable → 409 | Atomic decrement | No | 409 + alternatives | No |
| 24 | Refund on partial payment | `CancellationService.calculateRefund()` | `min(paid_amount, policy_refund_amount)` | Refund record | Calculated | ✅ Amount + policy | No |
| 25 | Payment captured, slot already gone | Exclusion constraint on bookings INSERT | Auto-refund immediately; no human needed | `booking.status = CONFLICT_REFUND` | Full immediate | ✅ Apology + refund | ✅ HIGH |

---

## 12. Payment Architecture & State Machine

### Payment State Machine

```
NOT_INITIATED ──► INITIATED (Razorpay order created)
                       │
                       ▼
                    PENDING (customer submits payment, awaiting capture)
                    │          │            │
                    ▼          ▼            ▼
                CAPTURED    FAILED      AMBIGUOUS (no webhook after 15 min)
                    │          │            │
                    ▼          │       Poll Razorpay API
            SETTLEMENT_PENDING │       │          │
                    │          │  CAPTURED     FAILED
                    ▼          ▼
                 SETTLED ◄─ Slot released
                    │
                    ▼
                REFUNDING (cancellation triggered)
                    │
                    ▼
                REFUNDED (gateway confirms)
```

### Webhook Processing — Idempotent Handler

```java
@Service
public class WebhookProcessor {

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void handleRazorpayWebhook(String signature, String rawBody) {
        // Step 1: Verify HMAC signature — reject if invalid
        razorpayService.verifyWebhookSignature(rawBody, signature);

        WebhookPayload payload = parsePayload(rawBody);

        // Step 2: Idempotent insert — ON CONFLICT DO NOTHING
        int inserted = jdbcTemplate.update("""
            INSERT INTO webhook_events
                (gateway, event_type, gateway_payment_id, gateway_order_id,
                 raw_payload, signature_verified, status)
            VALUES ('RAZORPAY', ?, ?, ?, ?::jsonb, true, 'PROCESSING')
            ON CONFLICT (gateway_payment_id, event_type) DO NOTHING
            """,
            payload.getEvent(), payload.getPaymentId(),
            payload.getOrderId(), rawBody
        );

        if (inserted == 0) {
            log.info("Duplicate webhook ignored: {} {}", payload.getEvent(), payload.getPaymentId());
            return; // Already processed or processing — safe to return 200
        }

        try {
            switch (payload.getEvent()) {
                case "payment.captured" -> handlePaymentCaptured(payload);
                case "payment.failed"   -> handlePaymentFailed(payload);
                case "refund.processed" -> handleRefundProcessed(payload);
                default -> log.info("Unhandled webhook event: {}", payload.getEvent());
            }
            updateWebhookStatus(payload.getPaymentId(), payload.getEvent(), "PROCESSED");
        } catch (Exception e) {
            updateWebhookStatus(payload.getPaymentId(), payload.getEvent(), "FAILED");
            throw e; // Allow retry via Razorpay's retry mechanism
        }
    }

    private void handlePaymentCaptured(WebhookPayload payload) {
        PaymentOrder order = paymentOrderRepository
            .findByGatewayOrderId(payload.getOrderId())
            .orElseThrow(() -> new PaymentOrderNotFoundException(payload.getOrderId()));

        BookingHold hold = holdRepository.findById(order.getHoldId())
            .orElseThrow();

        if (hold.getStatus() == HoldStatus.EXPIRED) {
            // Hold expired before webhook arrived — attempt reacquisition
            bookingConfirmationService.confirmWithExpiredHold(hold, order, payload);
            return;
        }

        // Normal flow: confirm booking
        bookingConfirmationService.confirm(hold, order, payload);
    }
}
```

### Payment Gateway Abstraction Layer

```java
public interface PaymentGateway {
    PaymentOrder createOrder(CreateOrderRequest request);
    PaymentVerification verifyPayment(String orderId, String paymentId, String signature);
    RefundResult initiateRefund(RefundRequest request);
    PaymentStatus fetchPaymentStatus(String gatewayOrderId);
    boolean verifyWebhookSignature(String payload, String signature);
}

@Service("razorpay")
@Primary
public class RazorpayGateway implements PaymentGateway { /* Razorpay SDK calls */ }

@Service("cashfree")
public class CashfreeGateway implements PaymentGateway { /* Cashfree SDK calls — standby */ }
```

---

## 13. Complete Database Schema

### Core Tables (SQL)

```sql
-- EXTENSIONS (run once)
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "btree_gist";
CREATE EXTENSION IF NOT EXISTS "postgis";
CREATE EXTENSION IF NOT EXISTS "pg_trgm";

-- USERS
CREATE TABLE users (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    email               VARCHAR(255) UNIQUE,
    phone               VARCHAR(20)  UNIQUE,
    email_verified      BOOLEAN NOT NULL DEFAULT FALSE,
    phone_verified      BOOLEAN NOT NULL DEFAULT FALSE,
    password_hash       VARCHAR(255),
    full_name           VARCHAR(255) NOT NULL,
    profile_photo_url   VARCHAR(500),
    language_preference VARCHAR(10)  NOT NULL DEFAULT 'en',
    oauth_provider      VARCHAR(50),
    oauth_provider_id   VARCHAR(255),
    account_status      VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    no_show_count       INTEGER NOT NULL DEFAULT 0,
    marketing_consent   BOOLEAN NOT NULL DEFAULT FALSE,
    whatsapp_consent    BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at       TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at          TIMESTAMPTZ,
    CONSTRAINT chk_users_contact CHECK (email IS NOT NULL OR phone IS NOT NULL)
);
CREATE INDEX idx_users_email  ON users (email)  WHERE email IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX idx_users_phone  ON users (phone)  WHERE phone IS NOT NULL AND deleted_at IS NULL;

-- TENANTS
CREATE TABLE tenants (
    id                       UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id            UUID NOT NULL REFERENCES users(id),
    business_name            VARCHAR(255) NOT NULL,
    gstin                    VARCHAR(20),
    pan_number               VARCHAR(15),
    business_email           VARCHAR(255),
    business_phone           VARCHAR(20),
    city                     VARCHAR(100),
    state                    VARCHAR(100),
    subscription_tier        VARCHAR(50)  NOT NULL DEFAULT 'STARTER',
    platform_commission_rate DECIMAL(5,4) NOT NULL DEFAULT 0.0300,
    kyc_status               VARCHAR(30)  NOT NULL DEFAULT 'PENDING',
    is_active                BOOLEAN NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at               TIMESTAMPTZ
);
CREATE UNIQUE INDEX idx_tenants_owner ON tenants (owner_user_id) WHERE deleted_at IS NULL;

-- TENANT CONFIG
CREATE TABLE tenant_config (
    id                        UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                 UUID NOT NULL UNIQUE REFERENCES tenants(id),
    advance_payment_required  BOOLEAN NOT NULL DEFAULT TRUE,
    advance_payment_percent   INTEGER NOT NULL DEFAULT 100,
    hold_duration_minutes     INTEGER NOT NULL DEFAULT 10,
    cancel_policy_48h_pct     INTEGER NOT NULL DEFAULT 100,
    cancel_policy_24h_pct     INTEGER NOT NULL DEFAULT 50,
    cancel_policy_lt24h_pct   INTEGER NOT NULL DEFAULT 0,
    gst_registered            BOOLEAN NOT NULL DEFAULT FALSE,
    gst_applicable_rate       DECIMAL(5,4) DEFAULT 0.1800,
    timezone                  VARCHAR(50)  NOT NULL DEFAULT 'Asia/Kolkata',
    reminder_hours_before     INTEGER NOT NULL DEFAULT 2,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- VENUES
CREATE TABLE venues (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    name             VARCHAR(255) NOT NULL,
    slug             VARCHAR(300) UNIQUE NOT NULL,
    description      TEXT,
    address_line1    VARCHAR(255) NOT NULL,
    city             VARCHAR(100) NOT NULL,
    state            VARCHAR(100) NOT NULL,
    pincode          VARCHAR(10)  NOT NULL,
    geolocation      GEOGRAPHY(POINT, 4326),
    google_place_id  VARCHAR(100),
    has_floodlights  BOOLEAN NOT NULL DEFAULT FALSE,
    has_washrooms    BOOLEAN NOT NULL DEFAULT FALSE,
    has_parking      BOOLEAN NOT NULL DEFAULT FALSE,
    has_changing_rooms BOOLEAN NOT NULL DEFAULT FALSE,
    cover_photo_url  VARCHAR(500),
    photos           TEXT[],
    is_active        BOOLEAN NOT NULL DEFAULT FALSE,
    is_verified      BOOLEAN NOT NULL DEFAULT FALSE,
    average_rating   DECIMAL(3,2) DEFAULT 0.00,
    review_count     INTEGER NOT NULL DEFAULT 0,
    meta_title       VARCHAR(160),
    meta_description VARCHAR(320),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at       TIMESTAMPTZ
);
CREATE INDEX idx_venues_geo    ON venues USING GIST (geolocation) WHERE is_active = TRUE AND deleted_at IS NULL;
CREATE INDEX idx_venues_city   ON venues (city) WHERE is_active = TRUE AND deleted_at IS NULL;
CREATE INDEX idx_venues_tenant ON venues (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX idx_venues_fts    ON venues USING GIN (to_tsvector('english', name || ' ' || COALESCE(description,'')));

-- GROUNDS
CREATE TABLE grounds (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    venue_id       UUID NOT NULL REFERENCES venues(id),
    tenant_id      UUID NOT NULL REFERENCES tenants(id),
    name           VARCHAR(100) NOT NULL,
    ground_type    VARCHAR(50)  NOT NULL,
    surface_details VARCHAR(255),
    length_meters  DECIMAL(6,2),
    width_meters   DECIMAL(6,2),
    capacity_players INTEGER,
    is_active      BOOLEAN NOT NULL DEFAULT TRUE,
    is_operational BOOLEAN NOT NULL DEFAULT TRUE,
    photos         TEXT[],
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at     TIMESTAMPTZ,
    UNIQUE (venue_id, name)
);
CREATE INDEX idx_grounds_venue  ON grounds (venue_id)  WHERE deleted_at IS NULL;
CREATE INDEX idx_grounds_tenant ON grounds (tenant_id) WHERE deleted_at IS NULL;

-- SPORTS
CREATE TABLE sports (
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name       VARCHAR(100) UNIQUE NOT NULL,
    code       VARCHAR(20)  UNIQUE NOT NULL,
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0
);

-- GROUND_SPORTS (which sports a ground supports)
CREATE TABLE ground_sports (
    id        UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    ground_id UUID NOT NULL REFERENCES grounds(id) ON DELETE CASCADE,
    sport_id  UUID NOT NULL REFERENCES sports(id),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (ground_id, sport_id)
);

-- OPERATING HOURS
CREATE TABLE operating_hours (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    ground_id   UUID NOT NULL REFERENCES grounds(id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 0 AND 6),
    open_time   TIME NOT NULL,
    close_time  TIME NOT NULL,
    is_closed   BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (ground_id, day_of_week)
);

-- PRICING RULES
CREATE TABLE pricing_rules (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    ground_id        UUID NOT NULL REFERENCES grounds(id) ON DELETE CASCADE,
    sport_id         UUID REFERENCES sports(id),
    rule_type        VARCHAR(30) NOT NULL,
    applies_to_days  INTEGER[],
    start_time       TIME,
    end_time         TIME,
    start_date       DATE,
    end_date         DATE,
    price_per_hour   INTEGER NOT NULL CHECK (price_per_hour > 0),
    priority         INTEGER NOT NULL DEFAULT 0,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_pricing_ground ON pricing_rules (ground_id) WHERE is_active = TRUE;

-- MAINTENANCE BLOCKS
CREATE TABLE maintenance_blocks (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id   UUID NOT NULL REFERENCES tenants(id),
    ground_id   UUID NOT NULL REFERENCES grounds(id),
    block_type  VARCHAR(30) NOT NULL DEFAULT 'MAINTENANCE',
    title       VARCHAR(255),
    start_time  TIMESTAMPTZ NOT NULL,
    end_time    TIMESTAMPTZ NOT NULL,
    created_by  UUID NOT NULL REFERENCES users(id),
    cancelled_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_maintenance_times CHECK (start_time < end_time)
);
ALTER TABLE maintenance_blocks
    ADD CONSTRAINT no_overlapping_maintenance
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    ) WHERE (cancelled_at IS NULL);

-- ═══════════════════════════════════════════════════════════════
-- BOOKING HOLDS — CONCURRENCY-CRITICAL TABLE
-- ═══════════════════════════════════════════════════════════════
CREATE TABLE booking_holds (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    ground_id        UUID NOT NULL REFERENCES grounds(id),
    sport_id         UUID REFERENCES sports(id),
    user_id          UUID NOT NULL REFERENCES users(id),
    channel_id       UUID NOT NULL,
    start_time       TIMESTAMPTZ NOT NULL,
    end_time         TIMESTAMPTZ NOT NULL,
    status           VARCHAR(20) NOT NULL DEFAULT 'HELD',
    expires_at       TIMESTAMPTZ NOT NULL,
    total_amount     INTEGER NOT NULL,
    advance_amount   INTEGER NOT NULL,
    idempotency_key  VARCHAR(255) UNIQUE NOT NULL,
    created_by       UUID NOT NULL REFERENCES users(id),
    ip_address       INET,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_hold_times   CHECK (start_time < end_time),
    CONSTRAINT chk_hold_amounts CHECK (advance_amount <= total_amount AND total_amount > 0)
);

-- THE MOST CRITICAL CONSTRAINT: Prevents overlapping holds on same ground
ALTER TABLE booking_holds
    ADD CONSTRAINT no_overlapping_holds
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    ) WHERE (status = 'HELD');

CREATE INDEX idx_holds_ground_time ON booking_holds (ground_id, start_time, end_time) WHERE status = 'HELD';
CREATE INDEX idx_holds_expires     ON booking_holds (expires_at) WHERE status = 'HELD';
CREATE INDEX idx_holds_user        ON booking_holds (user_id)    WHERE status = 'HELD';

-- ═══════════════════════════════════════════════════════════════
-- BOOKINGS — THE CONFIRMED RECORD
-- ═══════════════════════════════════════════════════════════════
CREATE TABLE bookings (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    hold_id          UUID REFERENCES booking_holds(id),
    channel_id       UUID NOT NULL,
    user_id          UUID NOT NULL REFERENCES users(id),
    customer_name    VARCHAR(255),
    customer_phone   VARCHAR(20),
    customer_email   VARCHAR(255),
    ground_id        UUID NOT NULL REFERENCES grounds(id),
    sport_id         UUID REFERENCES sports(id),
    booking_date     DATE NOT NULL,
    start_time       TIMESTAMPTZ NOT NULL,
    end_time         TIMESTAMPTZ NOT NULL,
    duration_minutes INTEGER NOT NULL,
    status           VARCHAR(30) NOT NULL DEFAULT 'CONFIRMED',
    cancel_reason    VARCHAR(50),
    cancelled_at     TIMESTAMPTZ,
    cancelled_by     UUID REFERENCES users(id),
    base_amount      INTEGER NOT NULL,
    discount_amount  INTEGER NOT NULL DEFAULT 0,
    tax_amount       INTEGER NOT NULL DEFAULT 0,
    total_amount     INTEGER NOT NULL,
    payment_status   VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    amount_paid      INTEGER NOT NULL DEFAULT 0,
    amount_due       INTEGER NOT NULL,
    external_booking_ref VARCHAR(255),
    external_platform    VARCHAR(100),
    owner_notes      TEXT,
    created_by       UUID NOT NULL REFERENCES users(id),
    qr_token         VARCHAR(500) UNIQUE,
    checked_in_at    TIMESTAMPTZ,
    confirmed_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_booking_times   CHECK (start_time < end_time),
    CONSTRAINT chk_booking_amounts CHECK (amount_due = total_amount - amount_paid)
);

-- PREVENTS DOUBLE BOOKING AT DB LEVEL — ABSOLUTE GUARANTEE
ALTER TABLE bookings
    ADD CONSTRAINT no_overlapping_bookings
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    ) WHERE (status NOT IN ('CANCELLED', 'RESCHEDULED', 'NO_SHOW'));

CREATE INDEX idx_bookings_ground_range ON bookings
    USING GIST (ground_id, tstzrange(start_time, end_time, '[)'))
    WHERE status NOT IN ('CANCELLED', 'RESCHEDULED', 'NO_SHOW');
CREATE INDEX idx_bookings_tenant       ON bookings (tenant_id);
CREATE INDEX idx_bookings_user         ON bookings (user_id);
CREATE INDEX idx_bookings_date         ON bookings (booking_date, ground_id);
CREATE INDEX idx_bookings_payment      ON bookings (payment_status, tenant_id) WHERE payment_status != 'FULLY_PAID';

-- BOOKING STATUS HISTORY (append-only)
CREATE TABLE booking_status_history (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id  UUID NOT NULL REFERENCES bookings(id),
    from_status VARCHAR(30),
    to_status   VARCHAR(30) NOT NULL,
    changed_by  UUID REFERENCES users(id),
    change_reason TEXT,
    metadata    JSONB,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_booking_history ON booking_status_history (booking_id, created_at);

-- PAYMENT ORDERS
CREATE TABLE payment_orders (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id       UUID REFERENCES bookings(id),
    hold_id          UUID REFERENCES booking_holds(id),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    user_id          UUID NOT NULL REFERENCES users(id),
    gateway          VARCHAR(30) NOT NULL DEFAULT 'RAZORPAY',
    gateway_order_id VARCHAR(100) UNIQUE NOT NULL,
    amount           INTEGER NOT NULL,
    currency         VARCHAR(5)  NOT NULL DEFAULT 'INR',
    payment_type     VARCHAR(30) NOT NULL,
    status           VARCHAR(30) NOT NULL DEFAULT 'CREATED',
    initiated_at     TIMESTAMPTZ,
    captured_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_payment_orders_hold    ON payment_orders (hold_id);
CREATE INDEX idx_payment_orders_status  ON payment_orders (status) WHERE status IN ('CREATED','PENDING');

-- WEBHOOK EVENTS (idempotency table)
CREATE TABLE webhook_events (
    id                 UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    gateway            VARCHAR(30)  NOT NULL DEFAULT 'RAZORPAY',
    event_type         VARCHAR(100) NOT NULL,
    gateway_payment_id VARCHAR(100),
    gateway_order_id   VARCHAR(100),
    status             VARCHAR(20)  NOT NULL DEFAULT 'RECEIVED',
    raw_payload        JSONB NOT NULL,
    signature_verified BOOLEAN NOT NULL DEFAULT FALSE,
    processed_at       TIMESTAMPTZ,
    last_error         TEXT,
    received_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
-- THE IDEMPOTENCY CONSTRAINT — same payment + same event = process once
CREATE UNIQUE INDEX idx_webhook_idempotency
    ON webhook_events (gateway_payment_id, event_type)
    WHERE gateway_payment_id IS NOT NULL;

-- PAYMENTS (confirmed payment records — immutable)
CREATE TABLE payments (
    id                 UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id         UUID NOT NULL REFERENCES bookings(id),
    payment_attempt_id UUID UNIQUE,
    tenant_id          UUID NOT NULL REFERENCES tenants(id),
    user_id            UUID NOT NULL REFERENCES users(id),
    amount             INTEGER NOT NULL,
    payment_type       VARCHAR(30) NOT NULL,
    method             VARCHAR(30) NOT NULL,
    gateway_payment_id VARCHAR(100) UNIQUE,
    is_offline         BOOLEAN NOT NULL DEFAULT FALSE,
    is_settled         BOOLEAN NOT NULL DEFAULT FALSE,
    tax_amount         INTEGER NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_payments_booking  ON payments (booking_id);
CREATE INDEX idx_payments_tenant   ON payments (tenant_id);
CREATE INDEX idx_payments_settled  ON payments (is_settled, tenant_id) WHERE is_settled = FALSE;

-- REFUND REQUESTS
CREATE TABLE refund_requests (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id       UUID NOT NULL REFERENCES bookings(id),
    payment_id       UUID NOT NULL REFERENCES payments(id),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    total_paid       INTEGER NOT NULL,
    refund_amount    INTEGER NOT NULL,
    cancellation_charge INTEGER NOT NULL DEFAULT 0,
    reason           VARCHAR(50) NOT NULL,
    status           VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    processing_attempts INTEGER NOT NULL DEFAULT 0,
    gateway_refund_id VARCHAR(100) UNIQUE,
    requested_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processed_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_refund_status ON refund_requests (status) WHERE status IN ('PENDING','FAILED');

-- INVOICES (immutable financial records)
CREATE TABLE invoices (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id       UUID NOT NULL REFERENCES tenants(id),
    booking_id      UUID NOT NULL REFERENCES bookings(id),
    invoice_number  VARCHAR(50) UNIQUE NOT NULL,
    invoice_type    VARCHAR(30) NOT NULL,
    supplier_name   VARCHAR(255) NOT NULL,
    supplier_gstin  VARCHAR(20),
    customer_name   VARCHAR(255) NOT NULL,
    subtotal_amount INTEGER NOT NULL,
    cgst_amount     INTEGER NOT NULL DEFAULT 0,
    sgst_amount     INTEGER NOT NULL DEFAULT 0,
    total_amount    INTEGER NOT NULL,
    sac_code        VARCHAR(10) DEFAULT '9996',
    status          VARCHAR(20) NOT NULL DEFAULT 'GENERATED',
    pdf_url         VARCHAR(500),
    invoice_date    DATE NOT NULL DEFAULT CURRENT_DATE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX idx_invoice_booking_type ON invoices (booking_id, invoice_type);

-- FINANCIAL LEDGER (append-only)
CREATE TABLE financial_ledger (
    id           UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id    UUID NOT NULL REFERENCES tenants(id),
    booking_id   UUID REFERENCES bookings(id),
    entry_type   VARCHAR(50) NOT NULL,
    gross_amount INTEGER NOT NULL,
    platform_fee INTEGER NOT NULL DEFAULT 0,
    gateway_fee  INTEGER NOT NULL DEFAULT 0,
    net_amount   INTEGER NOT NULL,
    reference_id VARCHAR(255),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_ledger_tenant  ON financial_ledger (tenant_id, created_at);

-- OUTBOX EVENTS (Transactional Outbox Pattern)
CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    aggregate_type  VARCHAR(50)  NOT NULL,
    aggregate_id    UUID NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    payload         JSONB NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    publish_attempts INTEGER NOT NULL DEFAULT 0,
    published_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_outbox_pending ON outbox_events (created_at) WHERE status = 'PENDING';

-- AUDIT LOGS (append-only, partitioned monthly)
CREATE TABLE audit_logs (
    id            UUID        NOT NULL DEFAULT uuid_generate_v4(),
    actor_user_id UUID        REFERENCES users(id),
    actor_role    VARCHAR(50),
    actor_ip      INET,
    action        VARCHAR(100) NOT NULL,
    entity_type   VARCHAR(50)  NOT NULL,
    entity_id     UUID        NOT NULL,
    tenant_id     UUID        REFERENCES tenants(id),
    old_value     JSONB,
    new_value     JSONB,
    change_summary TEXT,
    request_id    VARCHAR(100),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
) PARTITION BY RANGE (created_at);

CREATE TABLE audit_logs_2024_q4 PARTITION OF audit_logs
    FOR VALUES FROM ('2024-10-01') TO ('2025-01-01');
CREATE TABLE audit_logs_2025_q1 PARTITION OF audit_logs
    FOR VALUES FROM ('2025-01-01') TO ('2025-04-01');
-- (continue quarterly or monthly as volume grows)

CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id, created_at DESC);
CREATE INDEX idx_audit_tenant ON audit_logs (tenant_id, created_at DESC);

-- MEMBERSHIPS
CREATE TABLE membership_plans (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    name             VARCHAR(255) NOT NULL,
    plan_type        VARCHAR(30)  NOT NULL,
    duration_days    INTEGER      NOT NULL,
    price            INTEGER      NOT NULL,
    discount_percent INTEGER      NOT NULL DEFAULT 0,
    booking_credits  INTEGER      NOT NULL DEFAULT 0,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE customer_memberships (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id          UUID NOT NULL REFERENCES users(id),
    plan_id          UUID NOT NULL REFERENCES membership_plans(id),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    starts_at        TIMESTAMPTZ  NOT NULL,
    expires_at       TIMESTAMPTZ  NOT NULL,
    credits_total    INTEGER      NOT NULL DEFAULT 0,
    credits_used     INTEGER      NOT NULL DEFAULT 0,
    credits_remaining INTEGER GENERATED ALWAYS AS (credits_total - credits_used) STORED,
    auto_renew       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_credits CHECK (credits_used <= credits_total)
);
CREATE INDEX idx_memberships_user   ON customer_memberships (user_id, tenant_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_memberships_expiry ON customer_memberships (expires_at) WHERE status = 'ACTIVE';

-- COUPONS
CREATE TABLE coupons (
    id                   UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id            UUID REFERENCES tenants(id),
    code                 VARCHAR(50) UNIQUE NOT NULL,
    coupon_type          VARCHAR(30) NOT NULL,
    discount_percent     INTEGER,
    discount_amount      INTEGER,
    max_discount_amount  INTEGER,
    min_booking_amount   INTEGER NOT NULL DEFAULT 0,
    total_usage_limit    INTEGER,
    per_user_limit       INTEGER NOT NULL DEFAULT 1,
    times_used           INTEGER NOT NULL DEFAULT 0,
    valid_from           TIMESTAMPTZ NOT NULL,
    valid_until          TIMESTAMPTZ,
    is_active            BOOLEAN NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_coupons_code ON coupons (code) WHERE is_active = TRUE;

-- EQUIPMENT
CREATE TABLE equipment (
    id                       UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                UUID NOT NULL REFERENCES tenants(id),
    venue_id                 UUID NOT NULL REFERENCES venues(id),
    name                     VARCHAR(255) NOT NULL,
    sport_id                 UUID REFERENCES sports(id),
    total_quantity           INTEGER NOT NULL DEFAULT 0,
    available_quantity       INTEGER NOT NULL DEFAULT 0,
    rental_price_per_booking INTEGER NOT NULL DEFAULT 0,
    is_active                BOOLEAN NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_equipment_qty CHECK (available_quantity >= 0 AND available_quantity <= total_quantity)
);

CREATE TABLE equipment_reservations (
    id           UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id   UUID NOT NULL REFERENCES bookings(id),
    equipment_id UUID NOT NULL REFERENCES equipment(id),
    tenant_id    UUID NOT NULL REFERENCES tenants(id),
    quantity     INTEGER NOT NULL,
    rental_amount INTEGER NOT NULL DEFAULT 0,
    status       VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
    issued_at    TIMESTAMPTZ,
    returned_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- OPEN GAMES (Phase 2 tables — designed now, implemented Phase 2)
CREATE TABLE open_games (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id          UUID NOT NULL UNIQUE REFERENCES bookings(id),
    tenant_id           UUID NOT NULL REFERENCES tenants(id),
    host_user_id        UUID NOT NULL REFERENCES users(id),
    sport_id            UUID NOT NULL REFERENCES sports(id),
    game_type           VARCHAR(30) NOT NULL,
    total_spots         INTEGER NOT NULL,
    host_group_size     INTEGER NOT NULL DEFAULT 1,
    spots_available     INTEGER NOT NULL,
    min_players_required INTEGER,
    status              VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    is_private          BOOLEAN NOT NULL DEFAULT FALSE,
    auto_approve_joiners BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_spots CHECK (spots_available >= 0)
);

CREATE TABLE game_participants (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    game_id          UUID NOT NULL REFERENCES open_games(id),
    user_id          UUID NOT NULL REFERENCES users(id),
    participant_type VARCHAR(20) NOT NULL DEFAULT 'PLAYER',
    group_size       INTEGER NOT NULL DEFAULT 1,
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    joined_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    confirmed_at     TIMESTAMPTZ,
    UNIQUE (game_id, user_id)
);

-- NOTIFICATIONS
CREATE TABLE notifications (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id          UUID NOT NULL REFERENCES users(id),
    tenant_id        UUID REFERENCES tenants(id),
    event_type       VARCHAR(100) NOT NULL,
    channel          VARCHAR(20)  NOT NULL,
    recipient        VARCHAR(255) NOT NULL,
    subject          VARCHAR(255),
    body             TEXT NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'QUEUED',
    provider_msg_id  VARCHAR(255),
    sent_at          TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_notifications_status ON notifications (status) WHERE status IN ('QUEUED','FAILED');

-- EXTERNAL INTEGRATIONS
CREATE TABLE external_integrations (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id        UUID NOT NULL REFERENCES tenants(id),
    platform_code    VARCHAR(50) NOT NULL,
    platform_name    VARCHAR(100) NOT NULL,
    integration_type VARCHAR(30)  NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    last_sync_at     TIMESTAMPTZ,
    last_error       TEXT,
    sync_direction   VARCHAR(20)  DEFAULT 'INBOUND',
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, platform_code)
);

-- STAFF ASSIGNMENTS
CREATE TABLE staff_assignments (
    id                UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id         UUID NOT NULL REFERENCES tenants(id),
    user_id           UUID NOT NULL REFERENCES users(id),
    role              VARCHAR(50)  NOT NULL,
    can_create_bookings BOOLEAN NOT NULL DEFAULT TRUE,
    can_cancel_bookings BOOLEAN NOT NULL DEFAULT FALSE,
    can_view_financials BOOLEAN NOT NULL DEFAULT FALSE,
    can_process_refunds BOOLEAN NOT NULL DEFAULT FALSE,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    invited_by        UUID NOT NULL REFERENCES users(id),
    invited_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    accepted_at       TIMESTAMPTZ,
    UNIQUE (tenant_id, user_id)
);
```


---

## 14. ER Diagram

```mermaid
erDiagram
    users ||--o{ user_roles : "has"
    users ||--o| tenants : "owns"
    users ||--o{ staff_assignments : "assigned_as"
    users ||--o{ booking_holds : "creates"
    users ||--o{ bookings : "makes"
    users ||--o{ customer_memberships : "subscribes"
    users ||--o{ notifications : "receives"

    tenants ||--o{ venues : "owns"
    tenants ||--|| tenant_config : "configured_by"
    tenants ||--o{ staff_assignments : "has_staff"
    tenants ||--o{ bookings : "hosts"
    tenants ||--o{ financial_ledger : "records"
    tenants ||--o{ membership_plans : "offers"
    tenants ||--o{ external_integrations : "configures"

    venues ||--o{ grounds : "contains"
    grounds ||--o{ ground_sports : "supports"
    grounds ||--o{ operating_hours : "open_during"
    grounds ||--o{ pricing_rules : "priced_by"
    grounds ||--o{ maintenance_blocks : "blocked_by"
    grounds ||--o{ booking_holds : "held_on"
    grounds ||--o{ bookings : "booked_on"

    sports ||--o{ ground_sports : "played_at"

    booking_holds ||--o| bookings : "converts_to"
    booking_holds ||--o{ payment_orders : "initiates"

    bookings ||--o{ booking_status_history : "transitions"
    bookings ||--o{ payment_orders : "paid_via"
    bookings ||--o{ payments : "records"
    bookings ||--o{ refund_requests : "refunded_via"
    bookings ||--o{ invoices : "invoiced_by"
    bookings ||--o| open_games : "powers"
    bookings ||--o{ equipment_reservations : "reserves"

    payment_orders ||--o{ webhook_events : "receives"
    payment_orders ||--o| payments : "captures"

    refund_requests ||--o| refunds : "processed_as"
    invoices ||--o{ invoice_items : "contains"
    payments ||--o{ commissions : "generates"
    commissions ||--o{ settlements : "included_in"

    membership_plans ||--o{ customer_memberships : "subscribed_to"
    coupons ||--o{ coupon_redemptions : "redeemed_via"
    equipment ||--o{ equipment_reservations : "reserved_in"

    open_games ||--o{ game_participants : "has"
    open_games ||--o{ game_waitlist : "queues"

    external_integrations ||--o{ external_booking_references : "tracks"
    bookings ||--o{ external_booking_references : "referenced_by"

    outbox_events }o--|| bookings : "triggered_by"
    audit_logs }o--|| tenants : "scoped_to"
```

---

## 15. Spring Boot Backend Architecture

### Java Package Structure

```
src/main/java/com/grydyfynd/
│
├── GrydFyndApplication.java
│
├── config/
│   ├── SecurityConfig.java           # Spring Security, CORS, JWT filter chain
│   ├── RedisConfig.java              # Redis template, serializers
│   ├── RabbitMQConfig.java           # Exchange, queue, binding declarations
│   ├── JpaConfig.java                # Entity scan, auditing
│   ├── OpenApiConfig.java            # Swagger/OpenAPI 3.1
│   └── WebSocketConfig.java          # WebSocket endpoint configuration
│
├── common/
│   ├── exception/
│   │   ├── GlobalExceptionHandler.java   # @RestControllerAdvice
│   │   ├── SlotNotAvailableException.java
│   │   ├── BookingNotFoundException.java
│   │   ├── PaymentException.java
│   │   ├── TenantAccessDeniedException.java
│   │   └── IdempotencyConflictException.java
│   ├── response/
│   │   ├── ApiResponse.java          # Wrapper: {success, data, error, timestamp}
│   │   └── PagedResponse.java
│   ├── security/
│   │   ├── TenantContext.java        # ThreadLocal tenant + user context
│   │   ├── TenantSecurityFilter.java # Extracts JWT, sets TenantContext
│   │   └── JwtService.java           # Issue, validate, parse tokens
│   ├── validation/
│   │   ├── PhoneValidator.java
│   │   └── TimeRangeValidator.java
│   └── util/
│       ├── PaiseUtils.java           # Amount formatting (paise ↔ display)
│       ├── SlugUtils.java            # Venue slug generation
│       └── QrTokenUtils.java         # Signed QR token generation/verification
│
├── auth/
│   ├── controller/AuthController.java         # /api/v1/auth/*
│   ├── service/AuthService.java
│   ├── service/OtpService.java
│   ├── service/TokenService.java
│   ├── repository/RefreshTokenRepository.java
│   ├── repository/OtpRequestRepository.java
│   ├── dto/LoginRequest.java
│   ├── dto/OtpVerifyRequest.java
│   └── dto/TokenResponse.java
│
├── tenant/
│   ├── controller/TenantController.java       # /api/v1/tenants/*
│   ├── service/TenantService.java
│   ├── service/KycService.java
│   ├── service/StaffManagementService.java
│   ├── repository/TenantRepository.java
│   ├── repository/TenantConfigRepository.java
│   ├── entity/Tenant.java
│   ├── entity/TenantConfig.java
│   ├── entity/StaffAssignment.java
│   └── dto/ ...
│
├── venue/
│   ├── controller/
│   │   ├── VenuePublicController.java         # /api/v1/venues/* (public)
│   │   └── VenueManagementController.java     # /api/v1/owner/venues/* (owner)
│   ├── service/VenueService.java
│   ├── service/GroundService.java
│   ├── service/VenueSearchService.java        # PostGIS proximity queries
│   ├── repository/ ...
│   ├── entity/Venue.java
│   ├── entity/Ground.java
│   └── dto/ ...
│
├── inventory/
│   ├── controller/AvailabilityController.java # /api/v1/availability/*
│   ├── service/AvailabilityService.java       # Core: getAvailableSlots(), assertNoConflict()
│   ├── service/PricingService.java            # Price resolution from pricing_rules
│   ├── service/SlotCacheService.java          # Redis cache management
│   ├── repository/PricingRuleRepository.java
│   ├── repository/MaintenanceBlockRepository.java
│   └── dto/ ...
│
├── booking/
│   ├── controller/
│   │   ├── BookingController.java             # /api/v1/bookings/* (customer)
│   │   ├── StaffBookingController.java        # /api/v1/staff/bookings/* (staff)
│   │   └── CalendarController.java            # /api/v1/calendar/* (owner)
│   ├── service/
│   │   ├── BookingHoldService.java            # Atomic hold acquisition
│   │   ├── BookingConfirmationService.java    # Post-payment confirmation
│   │   ├── CancellationService.java           # Cancel + refund policy
│   │   ├── ReschedulingService.java           # Move booking to new slot
│   │   ├── RecurringBookingService.java       # Academy/team recurring slots
│   │   └── CalendarQueryService.java          # Calendar view assembly
│   ├── scheduler/
│   │   └── HoldExpiryScheduler.java           # Every 60s: expire stale holds
│   ├── websocket/
│   │   └── CalendarWebSocketHandler.java      # Broadcast slot changes in real-time
│   ├── repository/
│   │   ├── BookingHoldRepository.java
│   │   └── BookingRepository.java
│   ├── entity/
│   │   ├── BookingHold.java
│   │   └── Booking.java
│   └── dto/ ...
│
├── payment/
│   ├── controller/
│   │   ├── PaymentController.java             # /api/v1/payments/*
│   │   └── WebhookController.java             # /api/v1/webhooks/razorpay
│   ├── service/
│   │   ├── PaymentService.java                # Order creation, verification
│   │   ├── WebhookProcessor.java              # Idempotent webhook handling
│   │   ├── RefundService.java                 # Refund calculation + initiation
│   │   ├── ReconciliationService.java         # Daily reconciliation job
│   │   └── ManualPaymentService.java          # Cash/offline UPI recording
│   ├── gateway/
│   │   ├── PaymentGateway.java                # Interface
│   │   ├── RazorpayGateway.java               # Primary implementation
│   │   └── CashfreeGateway.java               # Standby implementation
│   ├── repository/ ...
│   ├── entity/
│   │   ├── PaymentOrder.java
│   │   ├── Payment.java
│   │   ├── WebhookEvent.java
│   │   └── RefundRequest.java
│   └── dto/ ...
│
├── invoice/
│   ├── service/
│   │   ├── InvoiceService.java                # Invoice creation, numbering
│   │   ├── PdfGenerationService.java          # iText PDF generation
│   │   └── InvoiceDeliveryService.java        # Email + WhatsApp delivery
│   ├── listener/
│   │   └── BookingConfirmedListener.java      # RabbitMQ consumer → triggers invoice
│   ├── repository/InvoiceRepository.java
│   ├── entity/Invoice.java
│   └── dto/ ...
│
├── financial/
│   ├── controller/
│   │   ├── OwnerFinancialController.java      # /api/v1/owner/financial/*
│   │   └── AdminFinancialController.java      # /api/v1/admin/financial/*
│   ├── service/
│   │   ├── LedgerService.java                 # Financial ledger entries
│   │   ├── CommissionService.java             # Commission calculation
│   │   └── SettlementService.java             # Settlement batch processing
│   └── repository/ ...
│
├── notification/
│   ├── service/
│   │   ├── NotificationService.java           # Routes to correct channel
│   │   ├── EmailService.java                  # AWS SES
│   │   ├── SmsService.java                    # MSG91
│   │   └── WhatsAppService.java               # Wati BSP
│   ├── listener/
│   │   └── NotificationEventListener.java     # RabbitMQ consumer
│   ├── scheduler/
│   │   └── OutboxPublisherScheduler.java       # Polls outbox_events every 5s
│   └── repository/ ...
│
├── integration/
│   ├── adapter/
│   │   ├── BookingChannelAdapter.java         # Interface for all channels
│   │   ├── PlayoApiAdapter.java               # (Phase 2) Playo API
│   │   ├── HudleApiAdapter.java               # (Phase 2) Hudle API
│   │   └── ManualEntryAdapter.java            # Always available: manual staff entry
│   ├── service/
│   │   ├── IntegrationSyncService.java
│   │   └── ReconciliationReportService.java
│   └── scheduler/
│       └── IntegrationHealthScheduler.java
│
├── audit/
│   ├── service/AuditLogService.java           # append() — INSERT only
│   ├── repository/AuditLogRepository.java
│   └── entity/AuditLog.java
│
├── admin/
│   ├── controller/AdminController.java        # /api/v1/admin/*
│   └── service/AdminService.java
│
└── analytics/
    ├── controller/AnalyticsController.java    # /api/v1/owner/analytics/*
    └── service/AnalyticsService.java          # SQL aggregation queries on read replica
```

### Design Patterns Used

| Pattern | Where Applied | Why |
|---------|--------------|-----|
| **Strategy** | `PaymentGateway` interface (Razorpay/Cashfree) | Switch gateways without changing business logic |
| **Adapter** | `BookingChannelAdapter` (all booking sources) | Add new channels without modifying booking engine |
| **Observer/Event-driven** | `OutboxPublisher` → RabbitMQ → listeners | Decouple notification, invoice, analytics from booking |
| **State Machine** | Booking and Payment state transitions | Explicit, testable state control; prevents illegal transitions |
| **Repository** | All Spring Data JPA repositories | Abstracts persistence; enables test doubles |
| **Template Method** | `BaseNotificationService` | Common delivery logic; channel-specific in subclasses |
| **Idempotent Receiver** | `WebhookProcessor`, `OutboxPublisher` | Safe retries; prevent duplicate processing |
| **Transactional Outbox** | `OutboxPublisher` + `outbox_events` table | Atomic booking + event publication |

---

## 16. Java Code Examples

### BookingConfirmationService — Post-Payment Confirmation

```java
@Service
@RequiredArgsConstructor
public class BookingConfirmationService {

    private final BookingHoldRepository holdRepository;
    private final BookingRepository bookingRepository;
    private final PaymentOrderRepository paymentOrderRepository;
    private final OutboxService outboxService;
    private final AuditLogService auditLogService;
    private final LedgerService ledgerService;
    private final TransactionTemplate transactionTemplate;

    public Booking confirm(BookingHold hold, PaymentOrder order, WebhookPayload webhook) {
        return transactionTemplate.execute(status -> {
            // Re-fetch with lock to ensure consistent state
            BookingHold lockedHold = holdRepository
                .findByIdForUpdate(hold.getId())  // SELECT FOR UPDATE
                .orElseThrow(() -> new BookingNotFoundException(hold.getId()));

            // Idempotency: booking may already exist if webhook retried
            Optional<Booking> existing = bookingRepository.findByHoldId(hold.getId());
            if (existing.isPresent()) {
                log.info("Booking already confirmed for hold {}", hold.getId());
                return existing.get();
            }

            if (lockedHold.getStatus() == HoldStatus.EXPIRED) {
                // Hold expired — attempt safe slot reacquisition
                return confirmWithExpiredHold(lockedHold, order, webhook);
            }

            // Create confirmed booking
            // Note: PostgreSQL exclusion constraint fires here if any conflict exists
            Booking booking = Booking.builder()
                .tenantId(lockedHold.getTenantId())
                .holdId(lockedHold.getId())
                .groundId(lockedHold.getGroundId())
                .userId(lockedHold.getUserId())
                .startTime(lockedHold.getStartTime())
                .endTime(lockedHold.getEndTime())
                .bookingDate(lockedHold.getStartTime().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate())
                .durationMinutes(calculateDuration(lockedHold))
                .status(BookingStatus.CONFIRMED)
                .totalAmount(lockedHold.getTotalAmount())
                .amountPaid(order.getAmount())
                .amountDue(lockedHold.getTotalAmount() - order.getAmount())
                .paymentStatus(determinePaymentStatus(lockedHold, order))
                .channelId(lockedHold.getChannelId())
                .createdBy(lockedHold.getCreatedBy())
                .confirmedAt(Instant.now())
                .qrToken(qrTokenUtils.generate(lockedHold))
                .build();

            Booking saved;
            try {
                saved = bookingRepository.save(booking);
            } catch (DataIntegrityViolationException e) {
                if (isExclusionConstraintViolation(e)) {
                    // Another booking occupies this slot — trigger auto-refund
                    log.error("Exclusion constraint: slot conflict at payment confirmation for hold {}", hold.getId());
                    initiateConflictRefund(order, lockedHold);
                    throw new SlotConflictAfterPaymentException(hold.getId());
                }
                throw e;
            }

            // Consume the hold
            lockedHold.setStatus(HoldStatus.CONSUMED);
            holdRepository.save(lockedHold);

            // Record payment
            Payment payment = Payment.builder()
                .bookingId(saved.getId())
                .tenantId(saved.getTenantId())
                .userId(saved.getUserId())
                .amount(order.getAmount())
                .gatewayPaymentId(webhook.getPaymentId())
                .method(webhook.getMethod())
                .build();
            paymentRepository.save(payment);

            // Ledger entry
            ledgerService.recordBookingPayment(saved, payment);

            // Publish events via outbox (atomic with this transaction)
            outboxService.publish("booking.confirmed", saved.getId(), buildConfirmedPayload(saved, payment));

            auditLogService.log(AuditAction.BOOKING_CONFIRMED, saved);

            return saved;
        });
    }

    private boolean isExclusionConstraintViolation(DataIntegrityViolationException e) {
        return e.getMessage() != null &&
               e.getMessage().contains("no_overlapping_bookings");
    }
}
```

### CancellationService — Refund Policy Enforcement

```java
@Service
public class CancellationService {

    public CancellationResult cancel(UUID bookingId, UUID cancelledBy, String reason) {
        return transactionTemplate.execute(status -> {
            Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(bookingId));

            if (booking.getStatus() == BookingStatus.CANCELLED) {
                throw new InvalidStateException("Booking already cancelled");
            }

            // Calculate refund per policy
            TenantConfig config = tenantConfigRepository.findByTenantId(booking.getTenantId());
            RefundCalculation refund = calculateRefund(booking, config);

            // Update booking status
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setCancelledAt(Instant.now());
            booking.setCancelledBy(cancelledBy);
            booking.setCancelReason(reason);
            bookingRepository.save(booking);

            // Status history (append-only)
            bookingStatusHistoryRepository.save(BookingStatusHistory.of(
                booking.getId(), BookingStatus.CONFIRMED, BookingStatus.CANCELLED, cancelledBy, reason
            ));

            // Initiate refund if applicable
            if (refund.getRefundAmount() > 0) {
                RefundRequest refundReq = RefundRequest.builder()
                    .bookingId(booking.getId())
                    .tenantId(booking.getTenantId())
                    .refundAmount(refund.getRefundAmount())
                    .cancellationCharge(refund.getCancellationCharge())
                    .reason(reason)
                    .status(RefundStatus.PENDING)
                    .build();
                refundRequestRepository.save(refundReq);
                outboxService.publish("refund.initiated", refundReq.getId(), refundReq);
            }

            outboxService.publish("booking.cancelled", booking.getId(),
                buildCancelledPayload(booking, refund));
            auditLogService.log(AuditAction.BOOKING_CANCELLED, booking);

            return new CancellationResult(booking, refund);
        });
    }

    private RefundCalculation calculateRefund(Booking booking, TenantConfig config) {
        long hoursUntilBooking = ChronoUnit.HOURS.between(Instant.now(), booking.getStartTime());
        int refundPct;

        if (hoursUntilBooking >= 48) {
            refundPct = config.getCancelPolicy48hPct();     // e.g., 100%
        } else if (hoursUntilBooking >= 24) {
            refundPct = config.getCancelPolicy24hPct();     // e.g., 50%
        } else {
            refundPct = config.getCancelPolicyLt24hPct();   // e.g., 0%
        }

        int refundAmount = (booking.getAmountPaid() * refundPct) / 100;
        int cancellationCharge = booking.getAmountPaid() - refundAmount;
        return new RefundCalculation(refundAmount, cancellationCharge, refundPct);
    }
}
```

---

## 17. REST API Specification

### Authentication APIs

| Method | Endpoint | Auth | Role | Description |
|--------|---------|------|------|-------------|
| POST | `/api/v1/auth/register` | None | — | Register with email/phone + password |
| POST | `/api/v1/auth/otp/request` | None | — | Request OTP for phone/email |
| POST | `/api/v1/auth/otp/verify` | None | — | Verify OTP, receive tokens |
| POST | `/api/v1/auth/google` | None | — | Google OAuth callback |
| POST | `/api/v1/auth/token/refresh` | Refresh token | — | Rotate access + refresh tokens |
| POST | `/api/v1/auth/logout` | Bearer | Any | Revoke refresh token |
| POST | `/api/v1/auth/logout-all` | Bearer | Any | Revoke all sessions |

**POST /api/v1/auth/otp/verify — Request/Response:**
```json
// Request
{ "identifier": "+919876543210", "otp": "482910", "purpose": "LOGIN" }

// Response 200
{
  "success": true,
  "data": {
    "accessToken": "eyJhbGc...",
    "refreshToken": "eyJhbGc...",
    "expiresIn": 900,
    "user": { "id": "uuid", "fullName": "Rajesh Kumar", "roles": ["CUSTOMER"] }
  }
}
```

### Availability APIs

| Method | Endpoint | Auth | Description |
|--------|---------|------|-------------|
| GET | `/api/v1/venues` | None | Search venues (lat, lng, radius, sport, date) |
| GET | `/api/v1/venues/{slug}` | None | Venue detail + ground list |
| GET | `/api/v1/availability/grounds/{groundId}/slots` | None | Available slots for a date |
| GET | `/api/v1/availability/grounds/{groundId}/calendar` | Bearer/Owner | Full calendar view |

**GET /api/v1/availability/grounds/{groundId}/slots — Response:**
```json
{
  "success": true,
  "data": {
    "groundId": "uuid",
    "date": "2024-01-15",
    "slots": [
      { "startTime": "06:00", "endTime": "07:00", "status": "AVAILABLE", "price": 80000 },
      { "startTime": "07:00", "endTime": "08:00", "status": "BOOKED",    "price": 80000 },
      { "startTime": "19:00", "endTime": "20:00", "status": "AVAILABLE", "price": 150000 },
      { "startTime": "20:00", "endTime": "21:00", "status": "HELD",      "price": 150000 }
    ],
    "currency": "INR",
    "note": "Prices shown in paise. HELD slots may become available soon."
  }
}
```

### Booking APIs

| Method | Endpoint | Auth | Role | Idempotent | Description |
|--------|---------|------|------|-----------|-------------|
| POST | `/api/v1/bookings/holds` | Bearer | CUSTOMER+ | ✅ `Idempotency-Key` header | Acquire 10-min hold |
| GET | `/api/v1/bookings/holds/{holdId}` | Bearer | CUSTOMER+ | — | Get hold status + countdown |
| DELETE | `/api/v1/bookings/holds/{holdId}` | Bearer | CUSTOMER+ | — | Release hold early |
| GET | `/api/v1/bookings` | Bearer | CUSTOMER | — | Customer's booking history |
| GET | `/api/v1/bookings/{bookingId}` | Bearer | CUSTOMER+ | — | Booking detail |
| POST | `/api/v1/bookings/{bookingId}/cancel` | Bearer | CUSTOMER+ | — | Cancel booking |
| POST | `/api/v1/bookings/{bookingId}/reschedule` | Bearer | CUSTOMER+ | — | Reschedule request |

**POST /api/v1/bookings/holds — Request/Response:**
```json
// Request (Idempotency-Key: "client-generated-uuid" in header)
{
  "groundId": "uuid",
  "sportId":  "uuid",
  "startTime": "2024-01-15T13:30:00Z",
  "endTime":   "2024-01-15T14:30:00Z"
}

// Response 201
{
  "success": true,
  "data": {
    "holdId": "uuid",
    "status": "HELD",
    "expiresAt": "2024-01-15T10:40:00Z",
    "countdownSeconds": 600,
    "totalAmount": 150000,
    "advanceAmount": 150000,
    "paymentOrderId": "order_RAZORPAY_ID"
  }
}

// Response 409 (slot taken)
{
  "success": false,
  "error": { "code": "SLOT_NOT_AVAILABLE", "message": "This slot is currently held by another customer." }
}
```

### Staff Booking APIs

| Method | Endpoint | Auth | Role | Description |
|--------|---------|------|------|-------------|
| POST | `/api/v1/staff/bookings` | Bearer | GROUND_STAFF+ | Create walk-in/phone booking |
| POST | `/api/v1/staff/bookings/{id}/payment/cash` | Bearer | GROUND_STAFF+ | Record cash payment |
| POST | `/api/v1/staff/bookings/{id}/payment/upi-link` | Bearer | GROUND_STAFF+ | Generate Razorpay UPI link |
| POST | `/api/v1/staff/maintenance-blocks` | Bearer | VENUE_MANAGER+ | Block ground for maintenance |

### Payment APIs

| Method | Endpoint | Auth | Description |
|--------|---------|------|-------------|
| POST | `/api/v1/payments/initiate` | Bearer | Create Razorpay order for hold |
| POST | `/api/v1/payments/verify` | Bearer | Frontend verification (supplementary) |
| POST | `/api/v1/webhooks/razorpay` | None (HMAC) | Razorpay webhook receiver |
| GET | `/api/v1/bookings/{id}/payments` | Bearer | Payment history for booking |
| POST | `/api/v1/bookings/{id}/refund` | Bearer/Owner | Request refund |

### Owner Dashboard APIs

| Method | Endpoint | Auth | Role | Description |
|--------|---------|------|------|-------------|
| GET | `/api/v1/owner/calendar` | Bearer | VENUE_OWNER+ | Full calendar (all grounds, all statuses) |
| GET | `/api/v1/owner/bookings` | Bearer | VENUE_OWNER+ | All bookings with filters |
| GET | `/api/v1/owner/analytics/revenue` | Bearer | VENUE_OWNER | Revenue summary (daily/monthly) |
| GET | `/api/v1/owner/analytics/occupancy` | Bearer | VENUE_OWNER | Occupancy % by ground |
| GET | `/api/v1/owner/analytics/outstanding` | Bearer | VENUE_OWNER | Bookings with unpaid balance |
| GET | `/api/v1/owner/settlements` | Bearer | VENUE_OWNER | Settlement history |
| GET | `/api/v1/owner/invoices` | Bearer | VENUE_OWNER | All generated invoices |
| PUT | `/api/v1/owner/venues/{id}/grounds/{gid}` | Bearer | VENUE_OWNER | Update ground details |
| POST | `/api/v1/owner/venues/{id}/grounds/{gid}/pricing` | Bearer | VENUE_OWNER | Set pricing rules |

### Admin APIs

| Method | Endpoint | Auth | Role | Description |
|--------|---------|------|------|-------------|
| GET | `/api/v1/admin/tenants` | Bearer | PLATFORM_ADMIN | List all tenants |
| PUT | `/api/v1/admin/tenants/{id}/kyc` | Bearer | PLATFORM_ADMIN | Verify/reject KYC |
| GET | `/api/v1/admin/settlements` | Bearer | FINANCE_MANAGER | All pending settlements |
| POST | `/api/v1/admin/settlements/{id}/approve` | Bearer | FINANCE_MANAGER | Approve payout |
| GET | `/api/v1/admin/audit-logs` | Bearer | PLATFORM_ADMIN | Audit log viewer |
| GET | `/api/v1/admin/integrations/health` | Bearer | PLATFORM_ADMIN | Integration status |

### WebSocket Endpoints

| Endpoint | Auth | Description |
|---------|------|-------------|
| `ws://api/v1/ws/calendar/{venantId}` | JWT query param | Real-time calendar updates for owner |
| `ws://api/v1/ws/hold/{holdId}` | JWT query param | Hold countdown + status (customer) |

**Calendar WebSocket message format:**
```json
{
  "type": "SLOT_STATUS_CHANGED",
  "groundId": "uuid",
  "date": "2024-01-15",
  "startTime": "19:00",
  "endTime": "20:00",
  "newStatus": "HELD",
  "source": "GRYDYFYND_WEB"
}
```

---

## 18. React Frontend Architecture

### Next.js App Router Structure

```
src/
├── app/
│   ├── layout.tsx                    # Root layout (providers, fonts)
│   ├── (public)/                     # No auth required — SSR for SEO
│   │   ├── page.tsx                  # Homepage
│   │   ├── venues/
│   │   │   ├── [city]/[sport]/
│   │   │   │   └── page.tsx          # "Football turfs in Chennai" (SSG + ISR 24h)
│   │   │   └── [slug]/
│   │   │       └── page.tsx          # Venue detail (SSR — real-time availability)
│   │   └── search/
│   │       └── page.tsx              # Search results (SSR)
│   ├── (auth)/                       # Auth flows
│   │   ├── login/page.tsx
│   │   ├── register/page.tsx
│   │   └── otp/page.tsx
│   ├── (customer)/                   # Customer dashboard (CSR after auth)
│   │   ├── layout.tsx                # Customer nav, auth guard
│   │   ├── bookings/
│   │   │   ├── page.tsx              # Booking history
│   │   │   ├── [id]/page.tsx         # Booking detail + QR pass
│   │   │   └── new/page.tsx          # Booking flow (slot → hold → payment)
│   │   ├── profile/page.tsx
│   │   └── memberships/page.tsx
│   ├── (owner)/                      # Owner dashboard (CSR after auth)
│   │   ├── layout.tsx                # Owner sidebar nav, auth guard
│   │   ├── calendar/page.tsx         # Unified booking calendar
│   │   ├── bookings/
│   │   │   ├── page.tsx              # All bookings + filters
│   │   │   └── new/page.tsx          # Walk-in booking (≤3 steps)
│   │   ├── venues/
│   │   │   ├── page.tsx
│   │   │   └── [id]/
│   │   │       ├── grounds/
│   │   │       └── pricing/
│   │   ├── analytics/page.tsx        # Revenue, occupancy, trends
│   │   ├── financial/page.tsx        # Payments, settlements, invoices
│   │   └── settings/page.tsx         # Staff, integrations, config
│   ├── (staff)/                      # Staff dashboard (CSR after auth)
│   │   ├── layout.tsx
│   │   ├── calendar/page.tsx         # Read-only calendar view
│   │   └── walkin/page.tsx           # Quick walk-in booking form
│   └── (admin)/                      # Platform admin (CSR)
│       ├── tenants/page.tsx
│       ├── settlements/page.tsx
│       └── audit/page.tsx
│
├── components/
│   ├── ui/                           # shadcn/ui base components
│   ├── booking/
│   │   ├── SlotGrid.tsx              # Availability grid with real-time updates
│   │   ├── BookingHoldCountdown.tsx  # 10-minute countdown timer
│   │   ├── CheckoutFlow.tsx          # Hold → Payment → Confirmation stepper
│   │   ├── RazorpayCheckout.tsx      # Razorpay widget integration
│   │   └── BookingCard.tsx
│   ├── calendar/
│   │   ├── UnifiedCalendar.tsx       # Owner's main calendar (day/week/month)
│   │   ├── CalendarSlot.tsx          # Individual slot with color coding
│   │   ├── MultiGroundView.tsx       # Side-by-side grounds
│   │   └── WalkInBookingModal.tsx    # Quick 3-step walk-in form
│   ├── venue/
│   │   ├── VenueCard.tsx             # Search result card
│   │   ├── VenueMap.tsx              # Google Maps integration
│   │   ├── VenueGallery.tsx
│   │   └── VenueSchema.tsx           # Schema.org JSON-LD (SSR)
│   ├── payment/
│   │   ├── PaymentStatusBadge.tsx
│   │   └── InvoiceDownload.tsx
│   └── layout/
│       ├── Header.tsx
│       ├── OwnerSidebar.tsx
│       └── MobileNav.tsx
│
├── lib/
│   ├── api/
│   │   ├── client.ts                 # Axios instance with JWT interceptor
│   │   ├── auth.ts
│   │   ├── bookings.ts
│   │   ├── availability.ts
│   │   ├── payments.ts
│   │   └── venues.ts
│   ├── hooks/
│   │   ├── useAvailability.ts        # TanStack Query for slot availability
│   │   ├── useBookingHold.ts         # Hold + countdown management
│   │   ├── useCalendarWebSocket.ts   # Real-time calendar via WebSocket
│   │   └── useHoldWebSocket.ts       # Hold status WebSocket
│   ├── store/
│   │   └── authStore.ts              # Zustand: user, tokens, tenant
│   └── utils/
│       ├── formatPaise.ts            # ₹150000 → "₹1,500"
│       └── formatSlot.ts             # Slot time formatting
│
└── styles/
    ├── globals.css                   # Tailwind base
    └── calendar.css                  # Calendar-specific styles
```

### Key Customer Journeys

**1. Venue Discovery → Booking (Happy Path):**
```
Homepage → Search (location/sport/date)
  → Venue List (SSR) → Venue Detail (SSR, real-time slots)
  → Select Slot → POST /bookings/holds (Idempotency-Key generated)
  → Checkout Page (10-min countdown) → Razorpay UPI/Card
  → Payment captured → WebSocket notifies frontend
  → Booking Confirmation (QR pass, PDF download, SMS)
```

**2. Walk-in Booking (Staff — ≤3 steps):**
```
Staff Dashboard → "New Walk-in" button
  → Step 1: Select ground + date + time (calendar grid)
  → Step 2: Customer name + phone
  → Step 3: Payment (Cash / Generate UPI Link)
  → Done — calendar updates in real-time
```

### Real-Time Availability — Hook

```typescript
// useCalendarWebSocket.ts
export function useCalendarWebSocket(tenantId: string) {
  const [slotUpdates, setSlotUpdates] = useState<SlotUpdate[]>([]);
  const queryClient = useQueryClient();

  useEffect(() => {
    const token = authStore.getState().accessToken;
    const ws = new WebSocket(
      `${WS_BASE}/api/v1/ws/calendar/${tenantId}?token=${token}`
    );

    ws.onmessage = (event) => {
      const update: SlotUpdate = JSON.parse(event.data);
      // Invalidate the availability cache for this ground+date
      queryClient.invalidateQueries({
        queryKey: ['availability', update.groundId, update.date]
      });
      setSlotUpdates(prev => [...prev, update]);
    };

    ws.onclose = () => {
      // Auto-reconnect after 3s
      setTimeout(() => { /* reconnect */ }, 3000);
    };

    return () => ws.close();
  }, [tenantId]);

  return { slotUpdates };
}
```

### BookingHoldCountdown Component

```typescript
// BookingHoldCountdown.tsx
export function BookingHoldCountdown({ expiresAt, holdId }: Props) {
  const [secondsLeft, setSecondsLeft] = useState(
    Math.max(0, differenceInSeconds(parseISO(expiresAt), new Date()))
  );

  useEffect(() => {
    const timer = setInterval(() => {
      setSecondsLeft(prev => {
        if (prev <= 1) {
          clearInterval(timer);
          // Hold expired — navigate back to slot selection
          router.push(`/venues/${slug}?expired=true`);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(timer);
  }, []);

  const minutes = Math.floor(secondsLeft / 60);
  const seconds = secondsLeft % 60;
  const isUrgent = secondsLeft < 120; // Red when < 2 min

  return (
    <div className={`countdown ${isUrgent ? 'text-red-600' : 'text-green-700'}`}>
      <span className="font-mono text-2xl">
        {String(minutes).padStart(2,'0')}:{String(seconds).padStart(2,'0')}
      </span>
      <p className="text-sm">Your slot is reserved. Complete payment before time runs out.</p>
    </div>
  );
}
```

---

## 19. Security Architecture

### JWT Strategy

```
Access Token:  15 minutes TTL | Contains: userId, tenantId, roles, sessionId
Refresh Token: 7 days TTL    | Stored: hashed in DB (refresh_tokens table) | HttpOnly cookie
Rotation:      Every refresh invalidates old refresh token | Force logout revokes all

JWT Payload:
{
  "sub": "user-uuid",
  "tenantId": "tenant-uuid",
  "roles": ["VENUE_OWNER"],
  "sessionId": "uuid",
  "iat": 1234567890,
  "exp": 1234568790
}
```

### Three-Layer Tenant Isolation

```
Layer 1 — JWT: tenantId embedded in every token
  Every request carries tenant context; no request parameter accepted for tenantId

Layer 2 — Service layer: Explicit ownership check on every fetch
  if (!entity.getTenantId().equals(TenantContext.getTenantId())) {
    auditLog.logSecurityViolation(...);
    throw new AccessDeniedException();
  }

Layer 3 — Repository: All queries tenant-scoped
  Optional<Booking> findByIdAndTenantId(UUID id, UUID tenantId);
  // NEVER expose findById() without tenantId in service-facing methods
```

### Webhook Security

```java
// Razorpay HMAC-SHA256 verification
public void verifyWebhookSignature(String payload, String signature) {
    try {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(webhookSecret.getBytes(), "HmacSHA256"));
        byte[] expectedBytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        String expectedHex = HexFormat.of().formatHex(expectedBytes);

        if (!MessageDigest.isEqual(expectedHex.getBytes(), signature.getBytes())) {
            auditLogService.log(WEBHOOK_SIGNATURE_INVALID, Map.of("signature", signature));
            throw new InvalidWebhookSignatureException();
        }
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
        throw new SecurityException("HMAC verification failed", e);
    }
}
```

### Security Controls Summary

| Control | Implementation |
|---------|---------------|
| Password hashing | BCrypt cost factor 12 |
| JWT signing | RS256 (asymmetric); private key in AWS Secrets Manager |
| OTP | 6-digit; 5 attempts max; 10-minute TTL; rate limit 3/hour per phone |
| SQL injection | Spring Data JPA parameterized queries; no native SQL string concatenation |
| XSS | React's default JSX escaping; `Content-Security-Policy` header |
| CSRF | Stateless JWT (no session cookies); CSRF not applicable for API; SameSite=Strict for cookies |
| CORS | Allow-list: GrydFynd domains only; no wildcard |
| Rate limiting | Redis sliding window; 100 req/min per IP for public APIs; 10 OTP/hour per phone |
| Payment data | Never store card details; Razorpay handles PCI-DSS scope |
| Webhook | HMAC-SHA256 + 5-minute timestamp tolerance + idempotency |
| File uploads | S3 pre-signed URLs; file type validation; max size 10MB |
| Secrets | AWS Secrets Manager; never in code or env files in repo |
| Audit log | Append-only; tamper-evident; 7-year retention |

---

## 20. Testing Strategy

### Test Pyramid

```
                  ┌─────────┐
                  │  E2E    │  10% — Playwright (critical journeys)
                ┌─┴─────────┴─┐
                │ Integration  │  30% — Testcontainers (Postgres + Redis + RabbitMQ)
              ┌─┴─────────────┴─┐
              │    Unit Tests    │  60% — JUnit 5 + Mockito (services, edge cases)
              └─────────────────┘
```

### Critical Test Cases

**Concurrency Test: 100 simultaneous booking requests for one slot**
```java
@Test
public void whenHundredConcurrentHoldAttempts_onlyOneShouldSucceed() throws InterruptedException {
    int threadCount = 100;
    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch doneLatch  = new CountDownLatch(threadCount);

    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger conflictCount = new AtomicInteger(0);

    for (int i = 0; i < threadCount; i++) {
        final int idx = i;
        executor.submit(() -> {
            try {
                startLatch.await(); // All threads start simultaneously
                HoldRequest req = HoldRequest.builder()
                    .groundId(GROUND_ID)
                    .startTime(START_TIME)
                    .endTime(END_TIME)
                    .userId(UUID.randomUUID()) // Different user per thread
                    .idempotencyKey("key-" + idx)
                    .build();
                bookingHoldService.acquireHold(req);
                successCount.incrementAndGet();
            } catch (SlotNotAvailableException e) {
                conflictCount.incrementAndGet();
            } finally {
                doneLatch.countDown();
            }
        });
    }

    startLatch.countDown(); // Fire all threads at once
    doneLatch.await(30, TimeUnit.SECONDS);

    assertThat(successCount.get()).isEqualTo(1);
    assertThat(conflictCount.get()).isEqualTo(99);

    // Verify DB has exactly one HELD record
    long heldCount = bookingHoldRepository.countByGroundIdAndStatus(GROUND_ID, HoldStatus.HELD);
    assertThat(heldCount).isEqualTo(1);
}
```

**Test: Duplicate webhook does not double-confirm**
```java
@Test
public void whenSameWebhookArrivesThreeTimes_onlyOneBookingCreated() {
    WebhookPayload payload = buildCapturedPayload(PAYMENT_ID, ORDER_ID);

    webhookProcessor.handleRazorpayWebhook(VALID_SIGNATURE, serialize(payload));
    webhookProcessor.handleRazorpayWebhook(VALID_SIGNATURE, serialize(payload));
    webhookProcessor.handleRazorpayWebhook(VALID_SIGNATURE, serialize(payload));

    long bookingCount = bookingRepository.countByHoldId(HOLD_ID);
    assertThat(bookingCount).isEqualTo(1);

    long webhookCount = webhookEventRepository
        .countByGatewayPaymentIdAndEventType(PAYMENT_ID, "payment.captured");
    assertThat(webhookCount).isEqualTo(1); // Only one record due to unique constraint
}
```

**Test: Hold expiry does not release holds with pending payments**
```java
@Test
public void whenHoldExpiredButPaymentPending_holdShouldNotBeReleased() {
    BookingHold hold = createExpiredHoldWithPendingPayment();
    when(razorpayService.fetchPaymentStatus(any())).thenReturn(PaymentStatus.PENDING);

    holdExpiryScheduler.expireHolds();

    BookingHold refreshed = holdRepository.findById(hold.getId()).get();
    assertThat(refreshed.getStatus()).isEqualTo(HoldStatus.HELD);
    assertThat(refreshed.getExpiresAt()).isAfter(Instant.now());
}
```

### Test Coverage Targets

| Module | Unit | Integration | Acceptance |
|--------|------|------------|-----------|
| BookingHoldService | 95% | 100% | Load test |
| WebhookProcessor | 100% | 100% | — |
| CancellationService | 90% | 90% | — |
| PaymentGateway | 85% | Sandbox | — |
| TenantIsolation | 100% | 100% | Pen test |
| ConcurrencyScenarios | — | 100% | 500 concurrent |

### Load Testing (k6)

```javascript
// k6 load test: 500 users attempting to book same slot
import http from 'k6/http';
import { check } from 'k6';

export let options = {
  vus: 500,
  duration: '30s',
};

export default function () {
  let res = http.post('http://api/api/v1/bookings/holds', JSON.stringify({
    groundId: GROUND_ID,
    startTime: '2024-01-15T13:30:00Z',
    endTime:   '2024-01-15T14:30:00Z',
  }), {
    headers: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${TOKEN}`,
                'Idempotency-Key': `key-${__VU}-${__ITER}` }
  });

  check(res, {
    'exactly one 201': (r) => r.status === 201,
    'or 409 conflict': (r) => r.status === 409,
    'no 500 errors':   (r) => r.status !== 500,
  });
}
// Acceptance criteria: exactly 1 success, 499 clean 409s, 0 server errors
```

---

## 21. DevOps & Deployment Architecture

### Infrastructure (AWS ap-south-1 — Mumbai)

```
Production Environment:

Route 53 (DNS)
  └── Cloudflare (CDN, DDoS, WAF, static assets)
        └── Application Load Balancer (ALB)
              ├── Next.js App (2× EC2 t3.medium) — Vercel alternative: use Vercel India
              └── Spring Boot API (2× EC2 t3.large)
                    ├── RDS PostgreSQL 16 (db.t3.large, Multi-AZ)
                    │     └── RDS Read Replica (db.t3.medium) — analytics queries
                    ├── ElastiCache Redis (cache.t3.medium, cluster mode disabled MVP)
                    ├── Amazon MQ (RabbitMQ) — managed, 2-node
                    ├── S3 (invoices, images, exports)
                    └── Secrets Manager (all credentials)

Background Workers (1× EC2 t3.small):
  Spring Batch: invoice generation, reconciliation, settlement
  Scheduled jobs: hold expiry, outbox publisher, reminder notifications

Monitoring:
  CloudWatch (metrics, logs, alarms)
  Sentry (application error tracking)
  Uptime Robot (external health checks)
  Grafana + CloudWatch Exporter (dashboards)
```

### Docker Compose (Local Development)

```yaml
version: '3.9'
services:
  postgres:
    image: postgis/postgis:16-3.4
    environment:
      POSTGRES_DB: grydyfynd
      POSTGRES_USER: grydyfynd
      POSTGRES_PASSWORD: dev_password
    ports: ["5432:5432"]
    volumes: [postgres_data:/var/lib/postgresql/data]

  redis:
    image: redis:7-alpine
    ports: ["6379:6379"]

  rabbitmq:
    image: rabbitmq:3.13-management
    ports: ["5672:5672", "15672:15672"]
    environment:
      RABBITMQ_DEFAULT_USER: grydyfynd
      RABBITMQ_DEFAULT_PASS: dev_password

  pgbouncer:
    image: bitnami/pgbouncer:latest
    environment:
      POSTGRESQL_HOST: postgres
      POSTGRESQL_USERNAME: grydyfynd
      POSTGRESQL_PASSWORD: dev_password
    ports: ["6432:6432"]

volumes:
  postgres_data:
```

### CI/CD Pipeline (GitHub Actions)

```yaml
# .github/workflows/main.yml
name: CI/CD Pipeline
on:
  push:
    branches: [main, develop]
  pull_request:
    branches: [main]

jobs:
  test:
    runs-on: ubuntu-latest
    services:
      postgres:
        image: postgis/postgis:16-3.4
        env: { POSTGRES_PASSWORD: test }
      redis:
        image: redis:7-alpine
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { java-version: '21', distribution: 'temurin' }
      - run: mvn test -Dspring.profiles.active=test

  build-and-deploy:
    needs: test
    if: github.ref == 'refs/heads/main'
    steps:
      - run: mvn package -DskipTests
      - run: docker build -t grydyfynd-api:${{ github.sha }} .
      - run: docker push $ECR_URI/grydyfynd-api:${{ github.sha }}
      - run: aws ecs update-service --force-new-deployment  # ECS rolling deploy
```

### Database Migration Strategy (Flyway)

```
src/main/resources/db/migration/
  V1__create_extensions.sql
  V2__create_users_roles.sql
  V3__create_tenants.sql
  V4__create_venues_grounds.sql
  V5__create_booking_holds_exclusion_constraint.sql   ← Critical migration
  V6__create_bookings_exclusion_constraint.sql        ← Critical migration
  V7__create_payment_tables.sql
  V8__create_invoice_tables.sql
  V9__create_audit_logs_partitions.sql
  V10__seed_sports_booking_channels.sql
```

**Golden rule:** Never drop or modify the exclusion constraints without a full migration plan and downtime window. These are the booking integrity guarantees.

### Branching Strategy (GitHub Flow)

```
main          → Production-ready; protected; requires PR + 2 approvals
develop       → Integration; CI runs on every push
feature/*     → Feature branches; merge into develop via PR
hotfix/*      → Emergency fixes; merge directly to main + backport to develop
release/*     → Release preparation; version bumping, changelog
```

---

## 22. Complete Development Roadmap

> All decisions are made. No approval gates between phases. Build in dependency order.

### Phase 1 — Foundation (Weeks 1–4)

**Objective:** Working auth, tenant onboarding, venue/ground management

**Backend tasks:**
- PostgreSQL setup with all extensions (uuid-ossp, btree_gist, postgis)
- Flyway migrations V1–V4 (users, tenants, venues, grounds, sports)
- Auth module: JWT RS256, OTP (MSG91), Google OAuth, RBAC
- Tenant module: registration, KYC submission, tenant config
- Venue module: CRUD for venues, grounds, operating hours, pricing rules
- Staff assignment management
- Global exception handler, audit log service, `TenantSecurityFilter`
- Docker Compose for local dev

**Frontend tasks:**
- Next.js 14 project setup (Tailwind, shadcn/ui, Zustand, TanStack Query)
- Auth pages (OTP login, Google OAuth)
- Owner onboarding flow (business registration, KYC upload)
- Venue management UI (create venue, add grounds, set hours)

**APIs delivered:**
- `/api/v1/auth/*`, `/api/v1/tenants/*`, `/api/v1/owner/venues/*`

**Testing:** Unit tests for AuthService, TenantService; integration tests with Testcontainers

**Done criteria:** Owner can register, complete KYC, create a venue with 3 grounds and pricing rules

---

### Phase 2 — Booking Engine (Weeks 5–10)

**Objective:** Concurrency-safe booking calendar — the core USP

**Backend tasks:**
- Flyway migrations V5–V6 (booking_holds + exclusion constraint, bookings + exclusion constraint)
- `AvailabilityService`: slot generation from operating hours + pricing rules
- `BookingHoldService`: Redis SETNX + DB lock + exclusion constraint
- `HoldExpiryScheduler`: 60s polling, payment-aware expiry logic
- `BookingConfirmationService`: post-payment confirmation, conflict refund
- `CalendarQueryService`: day/week/month views, multi-ground assembly
- `StaffBookingController`: walk-in, phone, WhatsApp booking entry
- `MaintenanceBlockService`: block creation with conflict detection
- `BookingChannelAdapter` interface + `ManualEntryAdapter`
- `IntegrationAdapter` for external platform manual entry
- `CalendarWebSocketHandler`: real-time slot broadcasts
- Outbox events wired for all booking events
- Idempotency key table and enforcement

**Frontend tasks:**
- Venue detail page with real-time slot grid (SSR + WebSocket)
- Booking flow: slot selection → 10-min hold → countdown
- Owner unified calendar (day/week/month, multi-ground, color-coded)
- Walk-in booking modal (3-step quick form)
- Staff dashboard with ground calendar
- WebSocket hook for live calendar updates
- Maintenance block UI

**APIs delivered:**
- `/api/v1/availability/*`, `/api/v1/bookings/holds`, `/api/v1/bookings/*`
- `/api/v1/staff/bookings`, `/api/v1/owner/calendar`, `ws://calendar`

**Testing:**
- Concurrency test: 100 threads → 1 slot → verify exactly 1 success
- Hold expiry test with pending payment
- Staff + online simultaneous booking test
- Server restart with active holds test

**Done criteria:** Create 100 concurrent booking attempts; exactly 1 succeeds; calendar updates in real-time on all connected devices; walk-in booking completes in ≤3 steps

---

### Phase 3 — Payments (Weeks 11–15)

**Objective:** Complete payment lifecycle with all failure scenarios handled

**Backend tasks:**
- Flyway migrations V7 (payment_orders, webhook_events, payments, refunds, outbox_events)
- `RazorpayGateway`: order creation, payment verification, refund API
- `WebhookController` + `WebhookProcessor`: HMAC validation, idempotent processing
- `PaymentService`: initiate, verify, status polling
- `RefundService`: calculation per policy, Razorpay refund, DLQ retry
- `ReconciliationService`: daily batch job comparing gateway settlement vs DB
- `ManualPaymentService`: cash recording, offline UPI reference
- `HoldExpiryScheduler` upgraded: gateway status check before releasing
- Ambiguous payment recovery workflow
- `CommissionService`: 3% deduction per online payment
- `SettlementService`: periodic settlement batches

**Frontend tasks:**
- Razorpay checkout integration (UPI intent, card, net banking)
- 10-min countdown + payment status polling
- Payment success/failure pages
- Booking detail with payment history
- Staff: manual cash/UPI recording
- Owner: outstanding balance report, settlement history

**APIs delivered:**
- `/api/v1/payments/*`, `/api/v1/webhooks/razorpay`, `/api/v1/owner/financial/*`

**Testing:** All 25 failure scenarios (see Section 11); duplicate webhook test; late payment test; refund DLQ retry test; sandbox payment end-to-end

**Done criteria:** Complete payment lifecycle works; all 25 failure scenarios handled; zero ambiguous payment states after reconciliation

---

### Phase 4 — Invoices & Financial Records (Weeks 16–17)

**Objective:** GST-compliant invoice generation and financial accountability

**Backend tasks:**
- Flyway migrations V8 (invoices, invoice_items, financial_ledger, settlements, payouts)
- `InvoiceService`: sequential numbering per tenant per year
- `PdfGenerationService`: iText7 — GST-compliant layout (supplier, customer, SAC code, CGST+SGST)
- `InvoiceDeliveryService`: email attachment via AWS SES; WhatsApp PDF via Wati
- RabbitMQ listener: `BookingConfirmedEvent` → trigger invoice generation
- Advance receipt generation on advance payment
- Credit note generation on refund
- Duplicate invoice prevention (unique constraint)
- Financial ledger entries for every payment/refund

**Frontend tasks:**
- Invoice PDF preview in browser
- Invoice download button (booking detail + owner invoice list)
- Owner financial report: revenue by day/month/ground
- Outstanding balance report with payment link generation

**APIs delivered:**
- `/api/v1/bookings/{id}/invoice`, `/api/v1/owner/invoices/*`

**Done criteria:** Every confirmed booking generates a GST-compliant PDF; invoice delivered by email within 10 seconds; booking confirmation not blocked by invoice failure

---

### Phase 5 — Customer Marketplace & SEO (Weeks 18–21)

**Objective:** Public-facing marketplace with full SEO

**Backend tasks:**
- Venue search API with PostGIS proximity (lat/lng, radius in km, sport, date filter)
- Availability cache population (slot_availability_cache) — refreshed on booking events
- SEO metadata API for venue pages (meta title, description, structured data)
- Sitemap generation endpoint
- Review submission + display (booking-verified only)
- Favourite venues
- Coupon validation and application at checkout

**Frontend tasks:**
- Homepage (search bar, featured cities, sports grid)
- Search results (SSR, filters, map view)
- Venue detail page (SSR for SEO): photos, slot grid, facilities, reviews
- City + sport landing pages (SSG + ISR): "Football turfs in Chennai"
- Schema.org JSON-LD: `SportsActivityLocation`, `Event`, `Review`
- OpenGraph meta tags for social sharing
- Sitemap.xml auto-generation
- Booking history + QR digital pass (customer)
- Cancellation self-service with refund policy display

**APIs delivered:**
- `GET /api/v1/venues` (search), `GET /api/v1/venues/{slug}` (detail)
- `GET /api/v1/venues/{slug}/reviews`, `POST /api/v1/venues/{slug}/reviews`

**Done criteria:** "Football turfs in Chennai" page appears in Google Search Console within 2 weeks of launch; venue detail pages load <1s; slot grid shows real-time availability

---

### Phase 6 — Owner Analytics & Staff Features (Weeks 22–24)

**Objective:** Complete owner and staff operational dashboards

**Backend tasks:**
- Analytics queries on read replica (revenue by day/ground/sport, occupancy %, peak hours heatmap)
- Outstanding balance report
- Customer CRM: booking history per customer, repeat booking stats
- Automated reminders: 24h + 2h before booking (SMS + WhatsApp)
- Abandoned booking recovery: email/SMS for incomplete holds
- QR check-in: generate signed JWT token; verify at venue
- No-show detection: flag customers who don't check in
- Staff activity tracking in audit log

**Frontend tasks:**
- Owner analytics dashboard: revenue charts, occupancy heatmap, top customers
- Customer management: search customers, view their history, blacklist
- QR code display on booking confirmation
- Staff check-in scanner (PWA camera API for QR scan)
- Notification settings (owner: configure reminder timing)

**Done criteria:** Owner can see yesterday's revenue, peak slots, and customers with outstanding balances from one dashboard

---

### Phase 7 — Memberships, Coupons & Equipment (Weeks 25–28)

**Objective:** Revenue-enhancing business features

**Backend tasks:**
- Membership plan CRUD (owner configures plans)
- Customer membership purchase (payment + membership activation)
- Atomic credit deduction at booking (no double-spend via `FOR UPDATE`)
- Membership expiry scheduler + renewal reminders
- Coupon creation (FLAT/PERCENT, usage limits, validity)
- Coupon validation at checkout (eligibility, usage count, per-user limit)
- Equipment catalog management
- Atomic equipment reservation at booking creation
- Equipment return tracking + damage recording

**Frontend tasks:**
- Membership purchase flow (customer)
- Membership status widget on customer dashboard
- Coupon code entry at checkout
- Owner: membership plan management, member list
- Owner: equipment inventory management
- Booking checkout: show equipment add-ons

**Done criteria:** Customer purchases membership; discount applied automatically on next booking; credit deduction is atomic (concurrent purchases don't exceed credits)

---

### Phase 8 — Open Games & Player Community (Weeks 29–33)

**Objective:** Player matchmaking and community features

**Backend tasks:**
- Open Game creation (linked to real turf booking, mandatory)
- Guaranteed Game vs Fill-to-Confirm logic
- Join request flow: individual, pair, group
- Host approval workflow
- Waitlist with auto-promotion (atomic spot decrement)
- Concurrent spot request handling (DB atomic update)
- Game cancellation cascade (cancel underlying booking, refund all)
- Roster lock at game start time

**Frontend tasks:**
- Open Games discovery (filter by sport, venue, date, skill level)
- Create game flow (book turf → configure game settings)
- Join game flow (request, await approval, payment)
- Game page: roster, waitlist, countdown to game
- Host management: approve/reject joiners, view roster
- QR check-in for participants

**Done criteria:** 10 players can join a game concurrently; exactly the right number of spots are confirmed; game cancellation triggers full refund cascade

---

### Phase 9 — External Integrations & Channel Manager (Weeks 34–37)

**Objective:** Automated sync with external platforms

**Backend tasks:**
- Playo API adapter (if API available; otherwise manual entry already works)
- Hudle API adapter
- Bi-directional sync: GrydFynd booking → external block; external booking → GrydFynd
- Conflict detection and reporting for external bookings
- Integration health monitoring (circuit breaker, alert dashboard)
- Nightly reconciliation report comparing external platform records with GrydFynd
- Webhook receiver for external platform events (if supported)

**Done criteria:** Owner connects Playo; GrydFynd automatically blocks slots confirmed on Playo; conflicts reported to owner dashboard

---

### Phase 10 — AI, Analytics & Advanced Features (Weeks 38–43)

**Objective:** Data-driven insights and AI assistance

**Backend tasks (Java):**
- Advanced analytics API: occupancy trends, revenue forecasting (rule-based, Java)
- Customer segmentation: frequent/lapsed/new/corporate (SQL-based)
- Dynamic pricing rules engine (time-of-day + occupancy-based, Java rule engine)
- AI owner assistant API (connects to Python ML service for forecasts; Java handles fallback)
- WhatsApp chatbot integration: answers availability queries, sends booking links

**Python ML microservice (separate deployment):**
- Demand forecasting (Prophet/scikit-learn): predict busy/slow periods
- Price optimization suggestions based on historical occupancy
- Player recommendation: similar venues, preferred sports
- REST API consumed by Java backend; Java handles graceful degradation

**Frontend tasks:**
- Advanced analytics dashboard: trend charts, cohort analysis, demand heatmap
- AI owner assistant chat widget
- Dynamic pricing configuration UI
- WhatsApp opt-in consent management

**Done criteria:** Owner can ask "What is my projected revenue next week?" and get a data-backed answer; system works 100% if Python service is down

---

### Phase 11 — Tournaments & Academies (Weeks 44–48)

**Objective:** Advanced booking use cases

**Backend tasks:**
- Tournament creation (organizer role)
- Team registration + entry fee collection
- Ground allocation from calendar (same atomic hold mechanism)
- Knockout and round-robin scheduling algorithms
- Fixture generation + match result tracking
- Academy batch creation (coach + student enrollment)
- Recurring ground reservation (creates N bookings atomically from calendar)
- Student fee collection (monthly)
- Attendance tracking per session

**Done criteria:** Tournament organizer creates a 16-team football tournament; grounds allocated without conflicts; fixtures auto-generated; bracket updates after each match result

---

### Phase 12 — Production Hardening & Launch (Weeks 49–52)

**Objective:** Security hardening, performance, monitoring, full E2E testing

**Tasks:**
- Penetration testing (tenant isolation, payment security, injection attacks)
- Load testing: 10,000 concurrent users, 500 simultaneous booking attempts
- Performance profiling: DB query optimization, N+1 elimination, index verification
- Disaster recovery drill: RDS restore, Redis failover, server restart
- Monitoring dashboards: CloudWatch alarms, Sentry alerts, Grafana panels
- Runbook documentation for all failure scenarios
- VAPT report and remediation
- Soft launch (10 pilot venues), beta feedback, bug fixes
- Full public launch

---

### Timeline Summary

| Phase | Duration | Cumulative | Key Milestone |
|-------|----------|-----------|---------------|
| Phase 1 — Foundation | 4 weeks | 4 weeks | Owner onboarding, venue management |
| Phase 2 — Booking Engine | 6 weeks | 10 weeks | ⭐ Calendar live, zero double bookings |
| Phase 3 — Payments | 5 weeks | 15 weeks | ⭐ Full payment lifecycle |
| Phase 4 — Invoices | 2 weeks | 17 weeks | GST invoices automated |
| Phase 5 — Marketplace + SEO | 4 weeks | 21 weeks | ⭐ Public marketplace live |
| Phase 6 — Analytics + Staff | 3 weeks | 24 weeks | Owner + staff dashboards |
| Phase 7 — Memberships + Equipment | 4 weeks | 28 weeks | Business features |
| Phase 8 — Open Games | 5 weeks | 33 weeks | ⭐ Player community |
| Phase 9 — Integrations | 4 weeks | 37 weeks | Playo/Hudle sync |
| Phase 10 — AI + Analytics | 6 weeks | 43 weeks | Data-driven features |
| Phase 11 — Tournament + Academy | 5 weeks | 48 weeks | Advanced booking types |
| Phase 12 — Production Hardening | 4 weeks | 52 weeks | ⭐ Full public launch |

**Total: ~52 weeks (12 months) for a team of 3–5 developers**
**MVP (Phases 1–6): ~24 weeks (6 months)** — bookable, payable, invoiced, with owner dashboard

---

## 23. Risks & Mitigations

| Risk | Likelihood | Impact | Mitigation |
|------|-----------|--------|-----------|
| Double booking in production | Medium | Critical | 3-layer defense (Redis + DB lock + exclusion constraint); concurrency load tests at 500 concurrent |
| Razorpay webhook never arrives | Medium | High | Active polling every 5 min for PENDING payments > 10 min via Spring Scheduler |
| Redis down during peak | Low | Medium | Application falls through to DB locking; correct but slower; Redis health alert |
| **Owner staff don't adopt walk-in entry** | **High** | **Critical** | Staff UI ≤3 steps; faster than whiteboard; show owners their double-booking history to motivate adoption |
| External marketplace has no API | High | Medium | Manual entry adapter always available; reconciliation report for verification |
| Payment captured but slot gone | Low | High | Auto-refund initiated immediately; ops alert; scenario tested before launch |
| Invoice PDF generation fails | Medium | Low | Booking confirmed before PDF; async retry via DLQ; booking ID is proof; PDF regeneratable on demand |
| Tenant data leak via manipulated API | Low | Critical | JWT tenantId not overridable; service-layer ownership check; PostgreSQL RLS as backstop |
| Webhook replay attack | Medium | High | HMAC-SHA256 + 5-minute timestamp tolerance + idempotency unique constraint |
| PostgreSQL primary failure | Low | Critical | RDS Multi-AZ automatic failover (<60s); circuit breaker opens during failover |
| GST invoice format changes | Low | Medium | Invoice template configurable; update without DB migration |
| WhatsApp template rejected by Meta | Medium | Medium | Pre-submit templates 4 weeks before launch; SMS fallback always available |

---

*End of GrydFynd Complete Implementation Plan*
*Version 1.0 | 2026-11-15 | All decisions final — no further approval gates*
