# Cancellation Policy Engine & Mixed-Payment Allocation

## Policy Schedule (Test-Mode Defaults Pending Production Commercial Sign-Off)
| Window Before Slot Start | Default Refund (bps) | Customer Allowed |
|---|---:|---|
| `>= 48h` (`tier1MinHours`) | `10000` (100%) | Yes |
| `24h` to `< 48h` (`tier2MinHours`) | `5000` (50%) | Yes |
| `< 24h` (before start) | `0` (0%) | Yes (slot released, 0 refund) |
| At or after `start_time` | N/A | **No** (disallowed for customers) |
| Venue-forced (`VENUE_REQUESTED`, `MAINTENANCE_RELATED`, `OPERATIONAL_CLOSURE`, `FORCE_MAJEURE`) | `10000` (100%) | Owner/Manager initiated |

## Integer Paise Arithmetic & Rounding
- All monetary computations use exact integer paise `long` floor division:
  `refundPaise = (validCollectedPaise * refundBps) / 10_000L`
  `cancellationChargePaise = maxAdditionalRefundPaise - calculatedRefundPaise`
- Zero floating-point math is used anywhere in entitlement or allocation calculations.

## Calculation Basis (`CancellationCalculationBasis`)
- `COLLECTED_PERCENT` *(Default)*: `bps` applied directly to `validCollectedPaise`, capped at remaining refundable balance.
- `BOOKING_VALUE_FEE`: Retained cancellation charge computed from `booking.priceSnapshotPaise * (10_000 - bps) / 10_000L`, deducted from `validCollectedPaise`.

## Mixed-Payment Allocation (`RefundAllocationStrategy`)
- `GATEWAY_FIRST_MOST_RECENT` *(Default)*: Allocates across `GATEWAY_VERIFIED`/`SIMULATED_DEV` records first (`receivedAt DESC, id ASC`), then `STAFF_RECORDED` offline records.
- `MOST_RECENT_FIRST`: Allocates strictly by `receivedAt DESC, id ASC`.
- `PROPORTIONAL`: Uses Largest Remainder (Hamilton) allocation weighted by each record's `remainingRefundablePaise`, guaranteeing exact paise sum conservation.

## Historical Pre-V10 Fallback
Bookings created prior to `V10` lack rows in `booking_cancellation_policy_snapshots`. `CancellationPolicyService.resolveEffectivePolicy` safely returns a transient `legacyFallback=true` default schedule without fabricating retroactive database rows.
