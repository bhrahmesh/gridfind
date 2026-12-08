package com.grydfynd.financial.ledger.entity;

import com.grydfynd.auth.entity.User;
import com.grydfynd.booking.entity.BookingDetails;
import com.grydfynd.financial.ledger.enums.LedgerTransactionStatus;
import com.grydfynd.financial.ledger.enums.LedgerTransactionType;
import com.grydfynd.payment.entity.PaymentCorrection;
import com.grydfynd.payment.entity.PaymentRecord;
import com.grydfynd.payment.entity.Refund;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "accounting_book_id", nullable = false)
    private AccountingBook accountingBook;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id")
    private Tenant tenant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LedgerTransactionStatus status = LedgerTransactionStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 50)
    private LedgerTransactionType transactionType;

    @Column(name = "source_event_type", nullable = false, length = 60)
    private String sourceEventType;

    @Column(name = "source_event_id", nullable = false)
    private UUID sourceEventId;

    @Column(name = "posting_purpose", nullable = false, length = 60)
    private String postingPurpose = "PRIMARY";

    @Column(name = "posting_rule_version", nullable = false)
    private int postingRuleVersion = 1;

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
    @JoinColumn(name = "payment_correction_id")
    private PaymentCorrection paymentCorrection;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_transaction_id")
    private LedgerTransaction reversalOfTransaction;

    @Column(name = "effective_at", nullable = false)
    private Instant effectiveAt = Instant.now();

    @Column(name = "posted_at")
    private Instant postedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdByUser;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public LedgerTransaction() {}

    public UUID getId() { return id; }
    public AccountingBook getAccountingBook() { return accountingBook; }
    public void setAccountingBook(AccountingBook accountingBook) { this.accountingBook = accountingBook; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public LedgerTransactionStatus getStatus() { return status; }
    public void setStatus(LedgerTransactionStatus status) { this.status = status; }
    public LedgerTransactionType getTransactionType() { return transactionType; }
    public void setTransactionType(LedgerTransactionType transactionType) { this.transactionType = transactionType; }
    public String getSourceEventType() { return sourceEventType; }
    public void setSourceEventType(String sourceEventType) { this.sourceEventType = sourceEventType; }
    public UUID getSourceEventId() { return sourceEventId; }
    public void setSourceEventId(UUID sourceEventId) { this.sourceEventId = sourceEventId; }
    public String getPostingPurpose() { return postingPurpose; }
    public void setPostingPurpose(String postingPurpose) { this.postingPurpose = postingPurpose; }
    public int getPostingRuleVersion() { return postingRuleVersion; }
    public void setPostingRuleVersion(int postingRuleVersion) { this.postingRuleVersion = postingRuleVersion; }
    public BookingDetails getBooking() { return booking; }
    public void setBooking(BookingDetails booking) { this.booking = booking; }
    public PaymentRecord getPaymentRecord() { return paymentRecord; }
    public void setPaymentRecord(PaymentRecord paymentRecord) { this.paymentRecord = paymentRecord; }
    public Refund getRefund() { return refund; }
    public void setRefund(Refund refund) { this.refund = refund; }
    public PaymentCorrection getPaymentCorrection() { return paymentCorrection; }
    public void setPaymentCorrection(PaymentCorrection paymentCorrection) { this.paymentCorrection = paymentCorrection; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LedgerTransaction getReversalOfTransaction() { return reversalOfTransaction; }
    public void setReversalOfTransaction(LedgerTransaction reversalOfTransaction) { this.reversalOfTransaction = reversalOfTransaction; }
    public Instant getEffectiveAt() { return effectiveAt; }
    public void setEffectiveAt(Instant effectiveAt) { this.effectiveAt = effectiveAt; }
    public Instant getPostedAt() { return postedAt; }
    public void setPostedAt(Instant postedAt) { this.postedAt = postedAt; }
    public User getCreatedByUser() { return createdByUser; }
    public void setCreatedByUser(User createdByUser) { this.createdByUser = createdByUser; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getCreatedAt() { return createdAt; }
}
