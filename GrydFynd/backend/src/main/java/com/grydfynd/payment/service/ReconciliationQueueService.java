package com.grydfynd.payment.service;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.payment.config.PaymentProperties;
import com.grydfynd.payment.entity.*;
import com.grydfynd.payment.enums.ReconciliationCaseStatus;
import com.grydfynd.payment.enums.ReconciliationCaseType;
import com.grydfynd.payment.enums.ReconciliationWorkStatus;
import com.grydfynd.payment.enums.ReconciliationWorkType;
import com.grydfynd.payment.repository.ReconciliationCaseRepository;
import com.grydfynd.payment.repository.ReconciliationWorkRepository;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Durable queue enqueueing and reconciliation manual-review case creation helper.
 */
@Service
public class ReconciliationQueueService {

    private static final List<ReconciliationWorkStatus> ACTIVE_WORK_STATUSES =
            List.of(ReconciliationWorkStatus.PENDING, ReconciliationWorkStatus.PROCESSING);

    private static final List<ReconciliationCaseStatus> OPEN_CASE_STATUSES =
            List.of(ReconciliationCaseStatus.OPEN, ReconciliationCaseStatus.IN_REVIEW, ReconciliationCaseStatus.RECONCILIATION_REQUESTED);

    private final ReconciliationWorkRepository workRepository;
    private final ReconciliationCaseRepository caseRepository;
    private final PaymentProperties properties;

    public ReconciliationQueueService(
            ReconciliationWorkRepository workRepository,
            ReconciliationCaseRepository caseRepository,
            PaymentProperties properties) {
        this.workRepository = workRepository;
        this.caseRepository = caseRepository;
        this.properties = properties;
    }

    @Transactional
    public ReconciliationWork enqueueWork(
            ReconciliationWorkType workType,
            UUID resourceId,
            Tenant tenant,
            BookingDetails booking,
            Instant nextAttemptAt) {

        var existing = workRepository.findByWorkTypeAndResourceIdAndStatusIn(workType, resourceId, ACTIVE_WORK_STATUSES);
        if (existing.isPresent()) {
            return existing.get();
        }

        ReconciliationWork work = new ReconciliationWork();
        work.setWorkType(workType);
        work.setResourceId(resourceId);
        work.setTenant(tenant);
        work.setBooking(booking);
        work.setStatus(ReconciliationWorkStatus.PENDING);
        work.setMaxAttempts(properties.getReconciliationMaxAttempts());
        work.setNextAttemptAt(nextAttemptAt != null ? nextAttemptAt : Instant.now());
        work.setUpdatedAt(Instant.now());

        try {
            return workRepository.save(work);
        } catch (DataIntegrityViolationException ex) {
            return workRepository.findByWorkTypeAndResourceIdAndStatusIn(workType, resourceId, ACTIVE_WORK_STATUSES)
                    .orElseThrow(() -> ex);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ReconciliationWork enqueueWorkNewTx(
            ReconciliationWorkType workType,
            UUID resourceId,
            Tenant tenant,
            BookingDetails booking,
            Instant nextAttemptAt) {
        return enqueueWork(workType, resourceId, tenant, booking, nextAttemptAt);
    }

    @Transactional
    public ReconciliationCase openOrUpdateCase(
            ReconciliationCaseType caseType,
            Tenant tenant,
            BookingDetails booking,
            PaymentAttempt paymentAttempt,
            PaymentRecord paymentRecord,
            Refund refund,
            WebhookEvent webhookEvent,
            ReconciliationWork work,
            String sanitizedReason) {

        if (work != null) {
            var existing = caseRepository.findByReconciliationWorkIdAndStatusIn(work.getId(), OPEN_CASE_STATUSES);
            if (existing.isPresent()) {
                ReconciliationCase c = existing.get();
                c.setSanitizedFailureReason(sanitizedReason);
                c.setAttemptCount(work.getAttemptCount());
                c.setLastAttemptedAt(Instant.now());
                c.setUpdatedAt(Instant.now());
                return caseRepository.save(c);
            }
        }

        ReconciliationCase c = new ReconciliationCase();
        c.setCaseNumber(generateCaseNumber());
        c.setTenant(tenant);
        c.setBooking(booking);
        c.setPaymentAttempt(paymentAttempt);
        c.setPaymentRecord(paymentRecord);
        c.setRefund(refund);
        c.setWebhookEvent(webhookEvent);
        c.setReconciliationWork(work);
        c.setCaseType(caseType);
        c.setStatus(ReconciliationCaseStatus.OPEN);
        c.setAttemptCount(work != null ? work.getAttemptCount() : 1);
        c.setLastAttemptedAt(Instant.now());
        c.setSanitizedFailureReason(sanitizedReason);
        c.setUpdatedAt(Instant.now());
        return caseRepository.save(c);
    }

    private String generateCaseNumber() {
        long suffix = ThreadLocalRandom.current().nextLong(100000L, 999999L);
        long ts = Instant.now().getEpochSecond() % 10000L;
        return "RC-" + ts + "-" + suffix;
    }
}
