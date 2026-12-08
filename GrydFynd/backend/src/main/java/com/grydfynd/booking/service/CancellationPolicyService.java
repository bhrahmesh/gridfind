package com.grydfynd.booking.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.payment.entity.BookingCancellationPolicySnapshot;
import com.grydfynd.payment.entity.CancellationPolicy;
import com.grydfynd.payment.enums.CancellationCalculationBasis;
import com.grydfynd.payment.enums.RefundAllocationStrategy;
import com.grydfynd.payment.repository.BookingCancellationPolicySnapshotRepository;
import com.grydfynd.payment.repository.CancellationPolicyRepository;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantRepository;
import com.grydfynd.tenant.service.TenantAccessService;
import com.grydfynd.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages configurable tenant cancellation policies and captures immutable
 * per-booking policy snapshots at reservation acquisition time so future
 * policy edits never retroactively alter existing customer entitlements.
 */
@Service
public class CancellationPolicyService {

    private final CancellationPolicyRepository policyRepository;
    private final BookingCancellationPolicySnapshotRepository snapshotRepository;
    private final TenantRepository tenantRepository;
    private final TenantAccessService tenantAccessService;

    public CancellationPolicyService(
            CancellationPolicyRepository policyRepository,
            BookingCancellationPolicySnapshotRepository snapshotRepository,
            TenantRepository tenantRepository,
            TenantAccessService tenantAccessService) {
        this.policyRepository = policyRepository;
        this.snapshotRepository = snapshotRepository;
        this.tenantRepository = tenantRepository;
        this.tenantAccessService = tenantAccessService;
    }

    public record EffectivePolicy(
            UUID snapshotId,
            UUID sourcePolicyId,
            String policyName,
            int policyVersion,
            int tier1MinHours,
            int tier1RefundBps,
            int tier2MinHours,
            int tier2RefundBps,
            int tier3RefundBps,
            int venueForcedRefundBps,
            CancellationCalculationBasis calculationBasis,
            RefundAllocationStrategy allocationStrategy,
            boolean legacyFallback,
            Instant policyEffectiveAt
    ) {}

    public record PolicyConfigDto(
            UUID policyId,
            UUID tenantId,
            String policyName,
            int version,
            int tier1MinHours,
            int tier1RefundBps,
            int tier2MinHours,
            int tier2RefundBps,
            int tier3RefundBps,
            int venueForcedRefundBps,
            String calculationBasis,
            String allocationStrategy,
            Instant effectiveFrom,
            Instant updatedAt
    ) {}

    public record UpdatePolicyCommand(
            String policyName,
            int tier1MinHours,
            int tier1RefundBps,
            int tier2MinHours,
            int tier2RefundBps,
            int tier3RefundBps,
            Integer venueForcedRefundBps,
            CancellationCalculationBasis calculationBasis,
            RefundAllocationStrategy allocationStrategy
    ) {}

    @Transactional(readOnly = true)
    public PolicyConfigDto getTenantPolicy(UUID tenantId, UUID actorUserId) {
        tenantAccessService.requireCalendarReadAccess(actorUserId, tenantId);
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));

        return policyRepository.findByTenantId(tenantId)
                .map(this::toDto)
                .orElseGet(() -> new PolicyConfigDto(
                        null,
                        tenant.getId(),
                        "Default Cancellation Policy",
                        1,
                        48,
                        10000,
                        24,
                        5000,
                        0,
                        10000,
                        CancellationCalculationBasis.COLLECTED_PERCENT.name(),
                        RefundAllocationStrategy.GATEWAY_FIRST_MOST_RECENT.name(),
                        Instant.now(),
                        Instant.now()
                ));
    }

    @Transactional
    public PolicyConfigDto updateTenantPolicy(UUID tenantId, UUID actorUserId, UpdatePolicyCommand cmd) {
        TenantAccessService.AccessContext ctx = tenantAccessService.requireOperationalMutationAccess(actorUserId, tenantId);
        if (!ctx.platformAdmin() && ctx.effectiveRole() != com.grydfynd.auth.enums.RoleType.VENUE_OWNER) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Only VENUE_OWNER or PLATFORM_ADMIN can modify tenant cancellation policies.");
        }

        validatePolicyInputs(cmd);

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId));

        Instant now = Instant.now();
        CancellationPolicy policy = policyRepository.findByTenantId(tenantId)
                .orElseGet(() -> {
                    CancellationPolicy created = new CancellationPolicy();
                    created.setTenant(tenant);
                    created.setVersion(0);
                    return created;
                });

        policy.setPolicyName(cmd.policyName() != null && !cmd.policyName().isBlank()
                ? cmd.policyName().trim()
                : "Tenant Cancellation Policy");
        policy.setVersion(policy.getVersion() + 1);
        policy.setTier1MinHours(cmd.tier1MinHours());
        policy.setTier1RefundBps(cmd.tier1RefundBps());
        policy.setTier2MinHours(cmd.tier2MinHours());
        policy.setTier2RefundBps(cmd.tier2RefundBps());
        policy.setTier3RefundBps(cmd.tier3RefundBps());
        if (cmd.venueForcedRefundBps() != null) {
            policy.setVenueForcedRefundBps(cmd.venueForcedRefundBps());
        }
        policy.setCalculationBasis(cmd.calculationBasis() != null
                ? cmd.calculationBasis()
                : CancellationCalculationBasis.COLLECTED_PERCENT);
        policy.setAllocationStrategy(cmd.allocationStrategy() != null
                ? cmd.allocationStrategy()
                : RefundAllocationStrategy.GATEWAY_FIRST_MOST_RECENT);
        policy.setEffectiveFrom(now);
        policy.setUpdatedByUser(ctx.user());
        policy.setUpdatedAt(now);

        return toDto(policyRepository.save(policy));
    }

    @Transactional
    public BookingCancellationPolicySnapshot capturePolicySnapshot(BookingDetails booking) {
        Optional<BookingCancellationPolicySnapshot> existing = snapshotRepository.findByBookingId(booking.getId());
        if (existing.isPresent()) {
            return existing.get();
        }

        CancellationPolicy policy = policyRepository.findByTenantId(booking.getTenant().getId()).orElse(null);

        BookingCancellationPolicySnapshot snap = new BookingCancellationPolicySnapshot();
        snap.setBooking(booking);
        snap.setTenant(booking.getTenant());
        snap.setPriceSnapshotPaise(booking.getPriceSnapshotPaise());

        if (policy != null) {
            snap.setSourcePolicy(policy);
            snap.setPolicyVersion(policy.getVersion());
            snap.setTier1MinHours(policy.getTier1MinHours());
            snap.setTier1RefundBps(policy.getTier1RefundBps());
            snap.setTier2MinHours(policy.getTier2MinHours());
            snap.setTier2RefundBps(policy.getTier2RefundBps());
            snap.setTier3RefundBps(policy.getTier3RefundBps());
            snap.setVenueForcedRefundBps(policy.getVenueForcedRefundBps());
            snap.setCalculationBasis(policy.getCalculationBasis());
            snap.setAllocationStrategy(policy.getAllocationStrategy());
            snap.setPolicyEffectiveAt(policy.getEffectiveFrom());
        } else {
            snap.setPolicyVersion(1);
            snap.setTier1MinHours(48);
            snap.setTier1RefundBps(10000);
            snap.setTier2MinHours(24);
            snap.setTier2RefundBps(5000);
            snap.setTier3RefundBps(0);
            snap.setVenueForcedRefundBps(10000);
            snap.setCalculationBasis(CancellationCalculationBasis.COLLECTED_PERCENT);
            snap.setAllocationStrategy(RefundAllocationStrategy.GATEWAY_FIRST_MOST_RECENT);
            snap.setPolicyEffectiveAt(booking.getCreatedAt() != null ? booking.getCreatedAt() : Instant.now());
        }

        return snapshotRepository.save(snap);
    }

    @Transactional(readOnly = true)
    public EffectivePolicy resolveEffectivePolicy(BookingDetails booking) {
        Optional<BookingCancellationPolicySnapshot> snapOpt = snapshotRepository.findByBookingId(booking.getId());
        if (snapOpt.isPresent()) {
            BookingCancellationPolicySnapshot s = snapOpt.get();
            return new EffectivePolicy(
                    s.getId(),
                    s.getSourcePolicy() != null ? s.getSourcePolicy().getId() : null,
                    "Booking Policy Snapshot v" + s.getPolicyVersion(),
                    s.getPolicyVersion(),
                    s.getTier1MinHours(),
                    s.getTier1RefundBps(),
                    s.getTier2MinHours(),
                    s.getTier2RefundBps(),
                    s.getTier3RefundBps(),
                    s.getVenueForcedRefundBps(),
                    s.getCalculationBasis(),
                    s.getAllocationStrategy(),
                    false,
                    s.getPolicyEffectiveAt()
            );
        }

        // Documented safe fallback for historical pre-V10 bookings without snapshots; never mutates history
        return new EffectivePolicy(
                null,
                null,
                "Legacy Default Policy Fallback (No Snapshot)",
                1,
                48,
                10000,
                24,
                5000,
                0,
                10000,
                CancellationCalculationBasis.COLLECTED_PERCENT,
                RefundAllocationStrategy.GATEWAY_FIRST_MOST_RECENT,
                true,
                booking.getCreatedAt() != null ? booking.getCreatedAt() : Instant.now()
        );
    }

    private void validatePolicyInputs(UpdatePolicyCommand cmd) {
        if (cmd.tier1MinHours() <= 0 || cmd.tier2MinHours() < 0) {
            throw new IllegalArgumentException("Threshold hours must be valid non-negative integers with tier1 > 0.");
        }
        if (cmd.tier1MinHours() <= cmd.tier2MinHours()) {
            throw new IllegalArgumentException("Tier 1 minimum hours must be strictly greater than Tier 2 minimum hours (non-overlapping tiers).");
        }
        validateBps(cmd.tier1RefundBps(), "tier1RefundBps");
        validateBps(cmd.tier2RefundBps(), "tier2RefundBps");
        validateBps(cmd.tier3RefundBps(), "tier3RefundBps");
        if (cmd.venueForcedRefundBps() != null) {
            validateBps(cmd.venueForcedRefundBps(), "venueForcedRefundBps");
        }
        if (cmd.tier1RefundBps() < cmd.tier2RefundBps() || cmd.tier2RefundBps() < cmd.tier3RefundBps()) {
            throw new IllegalArgumentException("Refund percentages must be monotonically non-increasing as cancellation nears start time.");
        }
    }

    private void validateBps(int bps, String field) {
        if (bps < 0 || bps > 10000) {
            throw new IllegalArgumentException(field + " must be between 0 and 10000 basis points.");
        }
    }

    private PolicyConfigDto toDto(CancellationPolicy p) {
        return new PolicyConfigDto(
                p.getId(),
                p.getTenant().getId(),
                p.getPolicyName(),
                p.getVersion(),
                p.getTier1MinHours(),
                p.getTier1RefundBps(),
                p.getTier2MinHours(),
                p.getTier2RefundBps(),
                p.getTier3RefundBps(),
                p.getVenueForcedRefundBps(),
                p.getCalculationBasis().name(),
                p.getAllocationStrategy().name(),
                p.getEffectiveFrom(),
                p.getUpdatedAt()
        );
    }
}
