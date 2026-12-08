package com.grydfynd.financial.settlement;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.common.exception.ResourceNotFoundException;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.ledger.entity.LedgerTransaction;
import com.grydfynd.financial.settlement.entity.SettlementAccrual;
import com.grydfynd.financial.settlement.enums.SettlementEligibilityStatus;
import com.grydfynd.financial.settlement.repository.SettlementAccrualRepository;
import com.grydfynd.inventory.enums.ReservationStatus;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.enums.PaymentVerificationType;
import com.grydfynd.payment.repository.PaymentCompensationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SettlementAccrualService {

    private final SettlementAccrualRepository accrualRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final FinancialProperties financialProperties;
    private final FinancialAuditService auditService;

    public SettlementAccrualService(
            SettlementAccrualRepository accrualRepository,
            PaymentCompensationRepository compensationRepository,
            FinancialProperties financialProperties,
            FinancialAuditService auditService) {
        this.accrualRepository = accrualRepository;
        this.compensationRepository = compensationRepository;
        this.financialProperties = financialProperties;
        this.auditService = auditService;
    }

    @Transactional
    public Optional<SettlementAccrual> createOrGetForOnlineCapture(
            PaymentRecord pr,
            LedgerTransaction captureTx,
            long recognizedCommissionPaise) {

        if (pr.getVerificationType() == PaymentVerificationType.STAFF_RECORDED) {
            return Optional.empty();
        }
        if (pr.isLateCapture() || compensationRepository.findByPaymentRecordId(pr.getId()).isPresent()) {
            return Optional.empty();
        }

        Optional<SettlementAccrual> existing = accrualRepository.findByPaymentRecordId(pr.getId());
        if (existing.isPresent()) {
            return existing;
        }

        ReservationStatus resStatus = pr.getBooking().getReservation().getReservationStatus();
        boolean simulatedFixtureEligible = financialProperties.isDevOrTestProfile()
                && pr.getVerificationType() == PaymentVerificationType.SIMULATED_DEV
                && resStatus == ReservationStatus.CONFIRMED;

        SettlementAccrual accrual = new SettlementAccrual();
        accrual.setTenant(pr.getTenant());
        accrual.setBooking(pr.getBooking());
        accrual.setPaymentRecord(pr);
        accrual.setLedgerTransaction(captureTx);
        accrual.setCurrency(pr.getCurrency());
        accrual.setGrossAmountPaise(pr.getAmountPaise());
        accrual.setCommissionDeductedPaise(recognizedCommissionPaise);
        accrual.setRefundDeductedPaise(0L);
        accrual.setNetAccrualPaise(Math.max(0L, (long) pr.getAmountPaise() - recognizedCommissionPaise));

        if (resStatus == ReservationStatus.CANCELLED || resStatus == ReservationStatus.EXPIRED) {
            accrual.setEligibilityStatus(SettlementEligibilityStatus.HOLD_DISPUTE);
            accrual.setEligibilityReason("Reservation " + resStatus + "; held pending refund accounting");
        } else if (simulatedFixtureEligible) {
            accrual.setEligibilityStatus(SettlementEligibilityStatus.ELIGIBLE);
            accrual.setEligibilityReason("Eligible under isolated SIMULATED_DEV test fixture (payout execution disabled)");
            accrual.setEligibleAt(Instant.now());
        } else {
            accrual.setEligibilityStatus(SettlementEligibilityStatus.PENDING_ELIGIBILITY);
            accrual.setEligibilityReason("Awaiting verified provider bank settlement & booking completion");
        }

        SettlementAccrual saved = accrualRepository.save(accrual);
        auditService.record(
                pr.getTenant(),
                "SETTLEMENT_ACCRUAL",
                saved.getId(),
                "SETTLEMENT_ACCRUAL_CREATED",
                null,
                ActorType.SYSTEM,
                saved.getNetAccrualPaise(),
                saved.getCurrency(),
                Map.of("eligibilityStatus", saved.getEligibilityStatus().name(), "paymentRecordId", pr.getId().toString()),
                pr.getCorrelationId()
        );
        return Optional.of(saved);
    }

    @Transactional
    public void applyRefundAdjustment(UUID paymentRecordId, long refundAmountPaise, long reversedCommissionPaise) {
        Optional<SettlementAccrual> opt = accrualRepository.findByPaymentRecordIdForUpdate(paymentRecordId);
        if (opt.isEmpty()) {
            return;
        }
        SettlementAccrual accrual = opt.get();
        accrual.setRefundDeductedPaise(accrual.getRefundDeductedPaise() + refundAmountPaise);
        accrual.setCommissionDeductedPaise(Math.max(0L, accrual.getCommissionDeductedPaise() - reversedCommissionPaise));
        long newNet = accrual.getGrossAmountPaise()
                - accrual.getCommissionDeductedPaise()
                - accrual.getRefundDeductedPaise();
        accrual.setNetAccrualPaise(newNet);

        if (accrual.getEligibilityStatus() == SettlementEligibilityStatus.IN_BATCH
                || accrual.getEligibilityStatus() == SettlementEligibilityStatus.APPROVED_BATCH) {
            accrual.setEligibilityReason("Post-batch-allocation refund adjustment applied (" + refundAmountPaise + " paise)");
        } else if (newNet <= 0L) {
            accrual.setEligibilityStatus(SettlementEligibilityStatus.NOT_SETTLEABLE);
            accrual.setEligibilityReason("Net payable exhausted by refund (" + accrual.getRefundDeductedPaise() + " paise)");
        }
        accrual.setUpdatedAt(Instant.now());
        accrualRepository.save(accrual);
    }

    @Transactional
    public SettlementAccrual markEligible(UUID accrualId, String reason, User actor) {
        SettlementAccrual accrual = accrualRepository.findById(accrualId)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement accrual not found: " + accrualId));
        if (accrual.getEligibilityStatus() == SettlementEligibilityStatus.IN_BATCH
                || accrual.getEligibilityStatus() == SettlementEligibilityStatus.APPROVED_BATCH) {
            return accrual;
        }
        if (accrual.getNetAccrualPaise() <= 0L) {
            throw new IllegalStateException("Cannot mark non-positive accrual as ELIGIBLE.");
        }
        accrual.setEligibilityStatus(SettlementEligibilityStatus.ELIGIBLE);
        accrual.setEligibilityReason(reason != null && !reason.isBlank() ? reason : "Approved for settlement eligibility");
        accrual.setEligibleAt(Instant.now());
        accrual.setUpdatedAt(Instant.now());
        SettlementAccrual saved = accrualRepository.save(accrual);

        auditService.record(
                saved.getTenant(),
                "SETTLEMENT_ACCRUAL",
                saved.getId(),
                "SETTLEMENT_ACCRUAL_ELIGIBLE",
                actor,
                ActorType.USER,
                saved.getNetAccrualPaise(),
                saved.getCurrency(),
                Map.of("reason", saved.getEligibilityReason()),
                null
        );
        return saved;
    }
}
