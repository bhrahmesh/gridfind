package com.grydfynd.financial.documents;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.booking.enums.ActorType;
import com.grydfynd.financial.audit.FinancialAuditService;
import com.grydfynd.financial.commission.entity.CommissionSnapshot;
import com.grydfynd.financial.commission.repository.CommissionSnapshotRepository;
import com.grydfynd.financial.config.FinancialProperties;
import com.grydfynd.financial.documents.entity.FinancialDocument;
import com.grydfynd.financial.documents.entity.FinancialDocumentJob;
import com.grydfynd.financial.documents.enums.DocumentJobStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import com.grydfynd.financial.documents.repository.FinancialDocumentJobRepository;
import com.grydfynd.financial.documents.repository.FinancialDocumentRepository;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.payment.enums.PaymentRecordStatus;
import com.grydfynd.payment.enums.RefundStatus;
import com.grydfynd.tenant.entity.Tenant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class DocumentGenerationService {

    public record DocumentJobEnqueuedEvent(UUID jobId) {}

    private final FinancialDocumentRepository documentRepository;
    private final FinancialDocumentJobRepository jobRepository;
    private final CommissionSnapshotRepository commissionSnapshotRepository;
    private final DocumentNumberService numberService;
    private final FinancialProperties properties;
    private final FinancialAuditService auditService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    public DocumentGenerationService(
            FinancialDocumentRepository documentRepository,
            FinancialDocumentJobRepository jobRepository,
            CommissionSnapshotRepository commissionSnapshotRepository,
            DocumentNumberService numberService,
            FinancialProperties properties,
            FinancialAuditService auditService,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.documentRepository = documentRepository;
        this.jobRepository = jobRepository;
        this.commissionSnapshotRepository = commissionSnapshotRepository;
        this.numberService = numberService;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public FinancialDocument requestTaxInvoiceIfEnabled(Tenant tenant, BookingDetails booking) {
        if (!properties.isTaxInvoicingEnabled()) {
            throw new IllegalStateException(
                    "Statutory GST tax invoice generation is disabled pending commercial and tax configuration approval.");
        }
        throw new UnsupportedOperationException("GST invoicing awaits approved commercial activation.");
    }

    @Transactional
    public FinancialDocument enqueuePaymentReceipt(PaymentRecord pr) {
        if (pr.getPaymentRecordStatus() != PaymentRecordStatus.RECORDED) {
            throw new IllegalStateException("Payment receipt cannot be issued for non-RECORDED payment.");
        }
        Optional<FinancialDocument> existing = documentRepository
                .findByDocumentTypeAndSourceEventTypeAndSourceEventId(
                        FinancialDocumentType.PAYMENT_RECEIPT, "PAYMENT_RECORD", pr.getId());
        if (existing.isPresent()) {
            return existing.get();
        }

        BookingDetails booking = pr.getBooking();
        Tenant tenant = pr.getTenant();
        Instant issuedAt = pr.getCapturedAt() != null ? pr.getCapturedAt() : pr.getReceivedAt();
        String docNumber = numberService.allocateNextNumber(tenant, FinancialDocumentType.PAYMENT_RECEIPT, issuedAt);

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("issuerBusinessName", tenant.getBusinessName());
        snapshot.put("issuerCity", tenant.getCity());
        snapshot.put("issuerState", tenant.getState());
        snapshot.put("bookingReference", booking.getBookingReference());
        snapshot.put("venueName", booking.getReservation().getGround().getVenue().getName());
        snapshot.put("groundName", booking.getReservation().getGround().getName());
        snapshot.put("slotStartTime", booking.getReservation().getStartTime().toString());
        snapshot.put("slotEndTime", booking.getReservation().getEndTime().toString());
        snapshot.put("customerName", resolveCustomerDisplayName(booking));
        snapshot.put("paymentRecordId", pr.getId().toString());
        snapshot.put("paymentMethod", pr.getPaymentMethod().name());
        snapshot.put("verificationType", pr.getVerificationType().name());
        snapshot.put("gatewayPaymentId", pr.getGatewayPaymentId() != null ? pr.getGatewayPaymentId() : "-");
        snapshot.put("externalRef", pr.getExternalTransactionRef() != null ? pr.getExternalTransactionRef() : "-");
        snapshot.put("amountPaise", pr.getAmountPaise());
        snapshot.put("currency", pr.getCurrency());
        snapshot.put("nonTaxNotice", "Non-tax payment receipt. Not a statutory GST tax invoice.");

        return createAndEnqueue(
                tenant,
                FinancialDocumentType.PAYMENT_RECEIPT,
                docNumber,
                pr.getVerificationType().name(),
                "PAYMENT_RECORD",
                pr.getId(),
                booking,
                pr,
                null,
                null,
                pr.getCurrency(),
                pr.getAmountPaise(),
                issuedAt,
                snapshot,
                pr.getCorrelationId()
        );
    }

    @Transactional
    public FinancialDocument enqueueRefundReceipt(Refund refund) {
        if (refund.getRefundStatus() != RefundStatus.PROCESSED) {
            throw new IllegalStateException(
                    "Refund receipt can only be issued for PROCESSED refunds (current: " + refund.getRefundStatus() + ").");
        }
        Optional<FinancialDocument> existing = documentRepository
                .findByDocumentTypeAndSourceEventTypeAndSourceEventId(
                        FinancialDocumentType.REFUND_RECEIPT, "REFUND", refund.getId());
        if (existing.isPresent()) {
            return existing.get();
        }

        BookingDetails booking = refund.getBooking();
        Tenant tenant = refund.getTenant();
        Instant issuedAt = refund.getProcessedAt() != null ? refund.getProcessedAt() : Instant.now();
        String docNumber = numberService.allocateNextNumber(tenant, FinancialDocumentType.REFUND_RECEIPT, issuedAt);

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("issuerBusinessName", tenant.getBusinessName());
        snapshot.put("bookingReference", booking.getBookingReference());
        snapshot.put("venueName", booking.getReservation().getGround().getVenue().getName());
        snapshot.put("refundReference", refund.getRefundReference());
        snapshot.put("refundMethod", refund.getRefundMethod().name());
        snapshot.put("verificationType", refund.getVerificationType().name());
        snapshot.put("refundReason", refund.getRefundReason().name());
        snapshot.put("gatewayRefundId", refund.getGatewayRefundId() != null ? refund.getGatewayRefundId() : "-");
        snapshot.put("externalRef", refund.getExternalTransactionRef() != null ? refund.getExternalTransactionRef() : "-");
        snapshot.put("amountPaise", refund.getAmountPaise());
        snapshot.put("currency", refund.getCurrency());
        snapshot.put("customerName", resolveCustomerDisplayName(booking));
        snapshot.put("nonTaxNotice", "Non-tax refund receipt.");

        return createAndEnqueue(
                tenant,
                FinancialDocumentType.REFUND_RECEIPT,
                docNumber,
                refund.getVerificationType().name(),
                "REFUND",
                refund.getId(),
                booking,
                refund.getPaymentRecord(),
                refund,
                null,
                refund.getCurrency(),
                refund.getAmountPaise(),
                issuedAt,
                snapshot,
                refund.getCorrelationReference()
        );
    }

    @Transactional
    public FinancialDocument enqueueCommissionStatement(CommissionSnapshot snapshot) {
        Optional<FinancialDocument> existing = documentRepository
                .findByDocumentTypeAndSourceEventTypeAndSourceEventId(
                        FinancialDocumentType.COMMISSION_STATEMENT, "COMMISSION_SNAPSHOT", snapshot.getId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Tenant tenant = snapshot.getTenant();
        BookingDetails booking = snapshot.getBooking();
        Instant issuedAt = Instant.now();
        String docNumber = numberService.allocateNextNumber(tenant, FinancialDocumentType.COMMISSION_STATEMENT, issuedAt);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantBusinessName", tenant.getBusinessName());
        payload.put("bookingReference", booking.getBookingReference());
        payload.put("paymentRecordId", snapshot.getPaymentRecord().getId().toString());
        payload.put("policyVersion", snapshot.getPolicyVersion());
        payload.put("rateBasisPoints", snapshot.getRateBasisPoints());
        payload.put("eligibleAmountPaise", snapshot.getEligibleAmountPaise());
        payload.put("recognizedCommissionPaise", snapshot.getRecognizedCommissionPaise());
        payload.put("reversedCommissionPaise", snapshot.getReversedCommissionPaise());
        payload.put("netCommissionPaise", snapshot.getRecognizedCommissionPaise() - snapshot.getReversedCommissionPaise());
        payload.put("snapshotStatus", snapshot.getStatus().name());
        payload.put("nonTaxNotice", "Marketplace commission statement (non-tax internal/partner summary).");

        return createAndEnqueue(
                tenant,
                FinancialDocumentType.COMMISSION_STATEMENT,
                docNumber,
                snapshot.getStatus().name(),
                "COMMISSION_SNAPSHOT",
                snapshot.getId(),
                booking,
                snapshot.getPaymentRecord(),
                null,
                null,
                snapshot.getCurrency(),
                snapshot.getRecognizedCommissionPaise() - snapshot.getReversedCommissionPaise(),
                issuedAt,
                payload,
                null
        );
    }

    @Transactional
    public FinancialDocument enqueueSettlementStatement(SettlementBatch batch) {
        Optional<FinancialDocument> existing = documentRepository
                .findByDocumentTypeAndSourceEventTypeAndSourceEventId(
                        FinancialDocumentType.SETTLEMENT_STATEMENT, "SETTLEMENT_BATCH", batch.getId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Tenant tenant = batch.getTenant();
        Instant issuedAt = batch.getApprovedAt() != null ? batch.getApprovedAt() : batch.getCreatedAt();
        String docNumber = numberService.allocateNextNumber(tenant, FinancialDocumentType.SETTLEMENT_STATEMENT, issuedAt);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantBusinessName", tenant.getBusinessName());
        payload.put("batchNumber", batch.getBatchNumber());
        payload.put("batchStatus", batch.getStatus().name());
        payload.put("periodStart", batch.getPeriodStart().toString());
        payload.put("periodEnd", batch.getPeriodEnd().toString());
        payload.put("grossEligibleAmountPaise", batch.getGrossEligibleAmountPaise());
        payload.put("deductionsPaise", batch.getDeductionsPaise());
        payload.put("netSettlementAmountPaise", batch.getNetSettlementAmountPaise());
        payload.put("payoutTransferExecuted", false);
        payload.put("payoutNotice", "Accrual & batch preparation statement only. Actual bank transfer / Route payout is DISABLED.");

        return createAndEnqueue(
                tenant,
                FinancialDocumentType.SETTLEMENT_STATEMENT,
                docNumber,
                batch.getStatus().name(),
                "SETTLEMENT_BATCH",
                batch.getId(),
                null,
                null,
                null,
                batch,
                batch.getCurrency(),
                batch.getNetSettlementAmountPaise(),
                issuedAt,
                payload,
                null
        );
    }

    @Transactional
    public FinancialDocument retryDocumentGeneration(UUID documentId) {
        FinancialDocument doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Financial document not found: " + documentId));
        FinancialDocumentJob job = jobRepository.findByFinancialDocumentId(documentId)
                .orElseThrow(() -> new IllegalStateException("Document generation job missing for: " + documentId));

        if (doc.getDocumentStatus() == FinancialDocumentStatus.GENERATED) {
            return doc;
        }
        doc.setDocumentStatus(FinancialDocumentStatus.PENDING);
        doc.setUpdatedAt(Instant.now());
        documentRepository.save(doc);

        job.setStatus(DocumentJobStatus.PENDING);
        job.setNextAttemptAt(Instant.now());
        job.setClaimToken(null);
        job.setLeaseOwner(null);
        job.setLeaseExpiresAt(null);
        job.setUpdatedAt(Instant.now());
        FinancialDocumentJob savedJob = jobRepository.save(job);
        eventPublisher.publishEvent(new DocumentJobEnqueuedEvent(savedJob.getId()));
        return doc;
    }

    private static String resolveCustomerDisplayName(BookingDetails booking) {
        if (booking.getCustomerName() != null && !booking.getCustomerName().isBlank()) {
            return booking.getCustomerName();
        }
        if (booking.getCustomer() != null && booking.getCustomer().getFullName() != null) {
            return booking.getCustomer().getFullName();
        }
        return "Guest Customer";
    }

    private FinancialDocument createAndEnqueue(
            Tenant tenant,
            FinancialDocumentType docType,
            String docNumber,
            String verificationLabel,
            String sourceEventType,
            UUID sourceEventId,
            BookingDetails booking,
            PaymentRecord paymentRecord,
            Refund refund,
            SettlementBatch batch,
            String currency,
            long totalAmountPaise,
            Instant issuedAt,
            Map<String, Object> snapshotMap,
            String correlationId) {

        String snapshotJson;
        try {
            snapshotJson = objectMapper.writeValueAsString(snapshotMap);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize document snapshot", ex);
        }

        FinancialDocument doc = new FinancialDocument();
        doc.setTenant(tenant);
        doc.setDocumentType(docType);
        doc.setDocumentNumber(docNumber);
        doc.setDocumentStatus(FinancialDocumentStatus.PENDING);
        doc.setTaxDocument(false);
        doc.setVerificationLabel(verificationLabel);
        doc.setSourceEventType(sourceEventType);
        doc.setSourceEventId(sourceEventId);
        doc.setBooking(booking);
        doc.setPaymentRecord(paymentRecord);
        doc.setRefund(refund);
        doc.setSettlementBatch(batch);
        doc.setCurrency(currency);
        doc.setTotalAmountPaise(totalAmountPaise);
        doc.setDocumentSnapshot(snapshotJson);
        doc.setIssuedAt(issuedAt != null ? issuedAt : Instant.now());
        FinancialDocument savedDoc = documentRepository.saveAndFlush(doc);

        FinancialDocumentJob job = new FinancialDocumentJob();
        job.setFinancialDocument(savedDoc);
        job.setTenant(tenant);
        job.setStatus(DocumentJobStatus.PENDING);
        job.setMaxAttempts(Math.max(1, properties.getDocumentMaxAttempts()));
        job.setNextAttemptAt(Instant.now());
        FinancialDocumentJob savedJob = jobRepository.saveAndFlush(job);

        auditService.record(
                tenant,
                "FINANCIAL_DOCUMENT",
                savedDoc.getId(),
                "FINANCIAL_DOCUMENT_ISSUED",
                null,
                ActorType.SYSTEM,
                totalAmountPaise,
                currency,
                Map.of("documentNumber", docNumber, "documentType", docType.name()),
                correlationId
        );

        eventPublisher.publishEvent(new DocumentJobEnqueuedEvent(savedJob.getId()));
        return savedDoc;
    }
}
