# Commission Policy & Snapshot Engine (M9C)

## 1. Commercial Safety Controls
Configured via `grydfynd.financial` in `application.yml`:
- `production-commission-enabled: false` (default — zero real commercial commission charged until commercial terms are finalized)
- `default-test-commission-bps: 300` (3.00% illustrative default fixture seeded in `V12` with `is_test_fixture = TRUE`, `applicable_payment_sources = 'ONLINE_ONLY'`, `refund_reversal_policy = 'PROPORTIONAL'`)
- `CommissionPolicyService.resolveEffectivePolicy` ignores `is_test_fixture = TRUE` policies whenever non-`dev`/`test` profiles run without explicit activation.

## 2. Effective-Dated Policy Resolution
`CommissionPolicyRepository.findEffectivePolicies(tenantId, effectiveAt)` orders candidates deterministically:
1. Tenant-specific override (`cp.tenant_id = :tenantId`) before platform default (`cp.tenant_id IS NULL`)
2. Highest `policy_version DESC`
3. Most recent `effective_from DESC` within `effective_from <= effectiveAt AND (effective_until IS NULL OR effective_until > effectiveAt)`.

## 3. Immutable Commission Snapshots & Integer Reversal Math
- On payment capture, `CommissionCalculationService.ensureSnapshotForPayment` persists a per-payment `commission_snapshots` record capturing policy version, rate bps, eligible amount, and exact integer paise fee: `(eligiblePaise * rateBps) / 10_000`.
- Editing or creating a newer `commission_policies` row never recalculates past snapshots.
- On partial/full refunds or downward payment corrections, cumulative proportional reversal computes `targetCumulative = (recognized * cumulativeRefunded) / eligibleAmountPaise` and posts `delta = clamp(targetCumulative - alreadyReversed)`. Multi-step partial refunds summing to `100%` always reverse the exact full commission with zero leftover paise dust and cannot exceed recognized commission.
- Unclassified pre-V11 historical payments receive `status = 'UNCLASSIFIED'` with `0` commission rather than fabricating historical fees.
