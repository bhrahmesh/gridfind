package com.grydfynd.financial.commission;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.commission.entity.CommissionPolicy;
import com.grydfynd.financial.commission.enums.ApplicablePaymentSources;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.commission.enums.RefundReversalPolicy;
import com.grydfynd.financial.commission.repository.CommissionPolicyRepository;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.tenant.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class CommissionPolicyService {

    private final CommissionPolicyRepository policyRepository;
    private final TenantRepository tenantRepository;
    private final FinancialProperties financialProperties;
    private final FinancialAuditService auditService;

    public CommissionPolicyService(
            CommissionPolicyRepository policyRepository,
            TenantRepository tenantRepository,
            FinancialProperties financialProperties,
            FinancialAuditService auditService) {
        this.policyRepository = policyRepository;
        this.tenantRepository = tenantRepository;
        this.financialProperties = financialProperties;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Optional<CommissionPolicy> resolveEffectivePolicy(UUID tenantId, Instant effectiveAt) {
        if (!financialProperties.isCommissionActiveForRuntime()) {
            return Optional.empty();
        }
        Instant ts = effectiveAt != null ? effectiveAt : Instant.now();
        List<CommissionPolicy> candidates = policyRepository.findEffectivePolicies(tenantId, ts);
        for (CommissionPolicy cp : candidates) {
            // In production profile, never use test-fixture policies
            if (cp.isTestFixture() && !financialProperties.isDevOrTestProfile()) {
                continue;
            }
            return Optional.of(cp);
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<CommissionPolicy> listPolicies(UUID tenantId) {
        return policyRepository.findByTenantScope(tenantId);
    }

    @Transactional
    public CommissionPolicy createPolicy(
            UUID tenantId,
            String policyCode,
            int rateBasisPoints,
            ApplicablePaymentSources applicableSources,
            CommissionRecognitionEvent recognitionEvent,
            RefundReversalPolicy refundReversalPolicy,
            Instant effectiveFrom,
            Instant effectiveUntil,
            boolean testFixture,
            User actorUser) {

        if (rateBasisPoints < 0 || rateBasisPoints > 10000) {
            throw new IllegalArgumentException("Commission rate basis points must be between 0 and 10000.");
        }
        if (testFixture && !financialProperties.isDevOrTestProfile()) {
            throw new IllegalStateException("Test fixture commission policies cannot be created in production profiles.");
        }

        Instant start = effectiveFrom != null ? effectiveFrom : Instant.now();
        if (effectiveUntil != null && !effectiveUntil.isAfter(start)) {
            throw new IllegalArgumentException("effectiveUntil must be strictly after effectiveFrom.");
        }

        Tenant tenant = tenantId != null
                ? tenantRepository.findById(tenantId)
                        .orElseThrow(() -> new ResourceNotFoundException("Tenant not found: " + tenantId))
                : null;

        String cleanCode = (policyCode != null && !policyCode.isBlank())
                ? policyCode.trim().toUpperCase()
                : (tenant != null ? "TENANT_POLICY" : "PLATFORM_POLICY");

        List<CommissionPolicy> existing = policyRepository.findByTenantScope(tenantId);
        int maxVersion = 0;
        for (CommissionPolicy prev : existing) {
            if (prev.getPolicyCode().equalsIgnoreCase(cleanCode)) {
                maxVersion = Math.max(maxVersion, prev.getPolicyVersion());
            }
            // Reject overlapping active windows for the same tenant scope & policy code
            if (prev.isActive() && prev.getPolicyCode().equalsIgnoreCase(cleanCode)) {
                boolean prevOpenEnded = prev.getEffectiveUntil() == null;
                boolean newOpenEnded = effectiveUntil == null;
                boolean overlaps = (newOpenEnded || prev.getEffectiveFrom().isBefore(effectiveUntil))
                        && (prevOpenEnded || start.isBefore(prev.getEffectiveUntil()));
                if (overlaps) {
                    // Close prior open-ended active version cleanly if new version supersedes forward in time
                    if (prevOpenEnded && start.isAfter(prev.getEffectiveFrom())) {
                        prev.setEffectiveUntil(start);
                        prev.setActive(false);
                        policyRepository.save(prev);
                    } else {
                        throw new IllegalArgumentException(
                                "Commission policy window overlaps existing active policy version " + prev.getPolicyVersion());
                    }
                }
            }
        }

        CommissionPolicy created = new CommissionPolicy();
        created.setTenant(tenant);
        created.setPolicyCode(cleanCode);
        created.setPolicyVersion(maxVersion + 1);
        created.setRateBasisPoints(rateBasisPoints);
        created.setCalculationBasis("ELIGIBLE_COLLECTED_PAISE");
        created.setApplicablePaymentSources(applicableSources != null ? applicableSources : ApplicablePaymentSources.ONLINE_ONLY);
        created.setRecognitionEvent(recognitionEvent != null ? recognitionEvent : CommissionRecognitionEvent.ON_CAPTURE);
        created.setRefundReversalPolicy(refundReversalPolicy != null ? refundReversalPolicy : RefundReversalPolicy.PROPORTIONAL);
        created.setEffectiveFrom(start);
        created.setEffectiveUntil(effectiveUntil);
        created.setTestFixture(testFixture);
        created.setActive(true);
        created.setCreatedByUser(actorUser);

        CommissionPolicy saved = policyRepository.save(created);
        auditService.record(
                tenant,
                "COMMISSION_POLICY",
                saved.getId(),
                "COMMISSION_POLICY_CREATED",
                actorUser,
                ActorType.SYSTEM,
                (long) rateBasisPoints,
                "BPS",
                Map.of(
                        "policyCode", saved.getPolicyCode(),
                        "policyVersion", saved.getPolicyVersion(),
                        "applicableSources", saved.getApplicablePaymentSources().name(),
                        "testFixture", saved.isTestFixture()
                ),
                null
        );
        return saved;
    }
}
