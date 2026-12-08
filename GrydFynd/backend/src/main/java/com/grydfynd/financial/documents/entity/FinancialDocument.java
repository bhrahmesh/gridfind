package com.grydfynd.financial.documents.entity;

import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.financial.documents.enums.FinancialDocumentStatus;
import com.grydfynd.financial.documents.enums.FinancialDocumentType;
import com.grydfynd.financial.settlement.entity.SettlementBatch;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "financial_documents")
public class FinancialDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 40)
    private FinancialDocumentType documentType;

    @Column(name = "document_number", nullable = false, unique = true, length = 60)
    private String documentNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_status", nullable = false, length = 30)
    private FinancialDocumentStatus documentStatus = FinancialDocumentStatus.PENDING;

    @Column(name = "is_tax_document", nullable = false)
    private boolean taxDocument = false;

    @Column(name = "verification_label", nullable = false, length = 40)
    private String verificationLabel;

    @Column(name = "source_event_type", nullable = false, length = 60)
    private String sourceEventType;

    @Column(name = "source_event_id", nullable = false)
    private UUID sourceEventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private BookingDetails booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_record_id")
    private PaymentRecord paymentRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_id")
    private Refund refund;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "settlement_batch_id")
    private SettlementBatch settlementBatch;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "total_amount_paise", nullable = false)
    private long totalAmountPaise;

    @Column(name = "document_snapshot", nullable = false, columnDefinition = "TEXT")
    private String documentSnapshot;

    @Column(name = "storage_reference", length = 255)
    private String storageReference;

    @Column(name = "content_checksum", length = 64)
    private String contentChecksum;

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt = Instant.now();

    @Column(name = "generated_at")
    private Instant generatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_document_id")
    private FinancialDocument supersedesDocument;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public FinancialDocument() {}

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public FinancialDocumentType getDocumentType() { return documentType; }
    public void setDocumentType(FinancialDocumentType documentType) { this.documentType = documentType; }
    public String getDocumentNumber() { return documentNumber; }
    public void setDocumentNumber(String documentNumber) { this.documentNumber = documentNumber; }
    public FinancialDocumentStatus getDocumentStatus() { return documentStatus; }
    public void setDocumentStatus(FinancialDocumentStatus documentStatus) { this.documentStatus = documentStatus; }
    public boolean isTaxDocument() { return taxDocument; }
    public void setTaxDocument(boolean taxDocument) { this.taxDocument = taxDocument; }
    public String getVerificationLabel() { return verificationLabel; }
    public void setVerificationLabel(String verificationLabel) { this.verificationLabel = verificationLabel; }
    public String getSourceEventType() { return sourceEventType; }
    public void setSourceEventType(String sourceEventType) { this.sourceEventType = sourceEventType; }
    public UUID getSourceEventId() { return sourceEventId; }
    public void setSourceEventId(UUID sourceEventId) { this.sourceEventId = sourceEventId; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public Refund getRefund() { return refund; }
    public void setRefund(Refund refund) { this.refund = refund; }
    public SettlementBatch getSettlementBatch() { return settlementBatch; }
    public void setSettlementBatch(SettlementBatch settlementBatch) { this.settlementBatch = settlementBatch; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public long getTotalAmountPaise() { return totalAmountPaise; }
    public void setTotalAmountPaise(long totalAmountPaise) { this.totalAmountPaise = totalAmountPaise; }
    public String getDocumentSnapshot() { return documentSnapshot; }
    public void setDocumentSnapshot(String documentSnapshot) { this.documentSnapshot = documentSnapshot; }
    public String getStorageReference() { return storageReference; }
    public void setStorageReference(String storageReference) { this.storageReference = storageReference; }
    public String getContentChecksum() { return contentChecksum; }
    public void setContentChecksum(String contentChecksum) { this.contentChecksum = contentChecksum; }
    public Long getFileSizeBytes() { return fileSizeBytes; }
    public void setFileSizeBytes(Long fileSizeBytes) { this.fileSizeBytes = fileSizeBytes; }
    public Instant getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Instant issuedAt) { this.issuedAt = issuedAt; }
    public Instant getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(Instant generatedAt) { this.generatedAt = generatedAt; }
    public FinancialDocument getSupersedesDocument() { return supersedesDocument; }
    public void setSupersedesDocument(FinancialDocument supersedesDocument) { this.supersedesDocument = supersedesDocument; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
