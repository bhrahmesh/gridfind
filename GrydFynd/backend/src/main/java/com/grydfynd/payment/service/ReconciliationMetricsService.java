package com.grydfynd.payment.service;

import com.grydfynd.payment.enums.CompensationStatus;
import com.grydfynd.payment.enums.ReconciliationCaseStatus;
import com.grydfynd.payment.enums.ReconciliationWorkStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.payment.repository.*;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes financial reconciliation & recovery health metrics for operational dashboards
 * and Spring Boot Actuator (/actuator/info).
 */
@Service
public class ReconciliationMetricsService implements InfoContributor {

    private final RefundRepository refundRepository;
    private final PaymentCompensationRepository compensationRepository;
    private final ReconciliationWorkRepository workRepository;
    private final ReconciliationCaseRepository caseRepository;
    private final WebhookEventRepository webhookEventRepository;

    public ReconciliationMetricsService(
            RefundRepository refundRepository,
            PaymentCompensationRepository compensationRepository,
            ReconciliationWorkRepository workRepository,
            ReconciliationCaseRepository caseRepository,
            WebhookEventRepository webhookEventRepository) {
        this.refundRepository = refundRepository;
        this.compensationRepository = compensationRepository;
        this.workRepository = workRepository;
        this.caseRepository = caseRepository;
        this.webhookEventRepository = webhookEventRepository;
    }

    public record ReconciliationMetricsDto(
            long pendingOrProcessingRefundCount,
            long reconciliationRequiredRefundCount,
            long failedRefundCount,
            long unresolvedCompensationCount,
            long pendingWorkCount,
            long manualReviewWorkCount,
            long openCaseCount,
            long oldestUnresolvedCaseAgeSeconds,
            Instant computedAt
    ) {}

    @Transactional(readOnly = true)
    public ReconciliationMetricsDto getMetrics() {
        long pendingOrProcessing = refundRepository.countByRefundStatus(RefundStatus.REQUESTED)
                + refundRepository.countByRefundStatus(RefundStatus.PROCESSING);
        long reconRequired = refundRepository.countByRefundStatus(RefundStatus.RECONCILIATION_REQUIRED);
        long failedRefunds = refundRepository.countByRefundStatus(RefundStatus.FAILED);
        long unresolvedCompensations = compensationRepository.countByStatus(CompensationStatus.REQUIRED)
                + compensationRepository.countByStatus(CompensationStatus.IN_PROGRESS);
        long pendingWork = workRepository.countByStatusIn(
                List.of(ReconciliationWorkStatus.PENDING, ReconciliationWorkStatus.PROCESSING)
        );
        long manualReviewWork = workRepository.countByStatus(ReconciliationWorkStatus.MANUAL_REVIEW);
        List<ReconciliationCaseStatus> openStatuses = List.of(
                ReconciliationCaseStatus.OPEN,
                ReconciliationCaseStatus.IN_REVIEW,
                ReconciliationCaseStatus.RECONCILIATION_REQUESTED
        );
        long openCases = caseRepository.countByStatusIn(openStatuses);
        Instant oldestCaseAt = caseRepository.findOldestCreatedAtByStatusIn(openStatuses);
        long oldestAgeSeconds = oldestCaseAt != null
                ? Math.max(0L, Duration.between(oldestCaseAt, Instant.now()).getSeconds())
                : 0L;

        return new ReconciliationMetricsDto(
                pendingOrProcessing,
                reconRequired,
                failedRefunds,
                unresolvedCompensations,
                pendingWork,
                manualReviewWork,
                openCases,
                oldestAgeSeconds,
                Instant.now()
        );
    }

    @Override
    public void contribute(Info.Builder builder) {
        try {
            ReconciliationMetricsDto m = getMetrics();
            Map<String, Object> reconMap = new LinkedHashMap<>();
            reconMap.put("pendingOrProcessingRefundCount", m.pendingOrProcessingRefundCount());
            reconMap.put("reconciliationRequiredRefundCount", m.reconciliationRequiredRefundCount());
            reconMap.put("failedRefundCount", m.failedRefundCount());
            reconMap.put("unresolvedCompensationCount", m.unresolvedCompensationCount());
            reconMap.put("pendingWorkCount", m.pendingWorkCount());
            reconMap.put("manualReviewWorkCount", m.manualReviewWorkCount());
            reconMap.put("openCaseCount", m.openCaseCount());
            reconMap.put("oldestUnresolvedCaseAgeSeconds", m.oldestUnresolvedCaseAgeSeconds());
            builder.withDetail("reconciliation", reconMap);
        } catch (Exception ignored) {
            // Never fail /actuator/info if schema migration hasn't run yet during bootstrap
        }
    }
}
