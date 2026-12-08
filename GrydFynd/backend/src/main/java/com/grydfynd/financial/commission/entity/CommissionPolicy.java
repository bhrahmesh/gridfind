package com.grydfynd.financial.commission.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.financial.commission.enums.ApplicablePaymentSources;
import com.grydfynd.financial.commission.enums.CommissionRecognitionEvent;
import com.grydfynd.financial.commission.enums.RefundReversalPolicy;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "commission_policies")
public class CommissionPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id")
    private Tenant tenant;

    @Column(name = "policy_code", nullable = false, length = 60)
    private String policyCode;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion = 1;

    @Column(name = "rate_basis_points", nullable = false)
    private int rateBasisPoints;

    @Column(name = "calculation_basis", nullable = false, length = 40)
    private String calculationBasis = "ELIGIBLE_COLLECTED_PAISE";

    @Enumerated(EnumType.STRING)
    @Column(name = "applicable_payment_sources", nullable = false, length = 30)
    private ApplicablePaymentSources applicablePaymentSources = ApplicablePaymentSources.ONLINE_ONLY;

    @Enumerated(EnumType.STRING)
    @Column(name = "recognition_event", nullable = false, length = 40)
    private CommissionRecognitionEvent recognitionEvent = CommissionRecognitionEvent.ON_CAPTURE;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_reversal_policy", nullable = false, length = 40)
    private RefundReversalPolicy refundReversalPolicy = RefundReversalPolicy.PROPORTIONAL;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom = Instant.now();

    @Column(name = "effective_until")
    private Instant effectiveUntil;

    @Column(name = "is_test_fixture", nullable = false)
    private boolean testFixture = false;

    @Column(nullable = false)
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdByUser;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public CommissionPolicy() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getPolicyCode() { return policyCode; }
    public void setPolicyCode(String policyCode) { this.policyCode = policyCode; }
    public int getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(int policyVersion) { this.policyVersion = policyVersion; }
    public int getRateBasisPoints() { return rateBasisPoints; }
    public void setRateBasisPoints(int rateBasisPoints) { this.rateBasisPoints = rateBasisPoints; }
    public String getCalculationBasis() { return calculationBasis; }
    public void setCalculationBasis(String calculationBasis) { this.calculationBasis = calculationBasis; }
    public ApplicablePaymentSources getApplicablePaymentSources() { return applicablePaymentSources; }
    public void setApplicablePaymentSources(ApplicablePaymentSources applicablePaymentSources) { this.applicablePaymentSources = applicablePaymentSources; }
    public CommissionRecognitionEvent getRecognitionEvent() { return recognitionEvent; }
    public void setRecognitionEvent(CommissionRecognitionEvent recognitionEvent) { this.recognitionEvent = recognitionEvent; }
    public RefundReversalPolicy getRefundReversalPolicy() { return refundReversalPolicy; }
    public void setRefundReversalPolicy(RefundReversalPolicy refundReversalPolicy) { this.refundReversalPolicy = refundReversalPolicy; }
    public Instant getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(Instant effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public Instant getEffectiveUntil() { return effectiveUntil; }
    public void setEffectiveUntil(Instant effectiveUntil) { this.effectiveUntil = effectiveUntil; }
    public boolean isTestFixture() { return testFixture; }
    public void setTestFixture(boolean testFixture) { this.testFixture = testFixture; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public User getCreatedByUser() { return createdByUser; }
    public void setCreatedByUser(User createdByUser) { this.createdByUser = createdByUser; }
    public Instant getCreatedAt() { return createdAt; }
}
