package com.grydfynd.booking.entity;

import com.grydfynd.booking.enums.BookingSource;
import com.grydfynd.booking.enums.CancellationReasonCode;
import com.grydfynd.auth.entity.User;
import com.grydfynd.inventory.entity.InventoryReservation;
import com.grydfynd.payment.enums.BookingPaymentOutcome;
import com.grydfynd.tenant.entity.Tenant;
import com.grydfynd.venue.entity.PricingRule;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "booking_details")
public class BookingDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false, unique = true)
    private InventoryReservation reservation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "customer_id")
    private User customer;

    @Column(name = "customer_name", length = 255)
    private String customerName;

    @Column(name = "customer_phone", length = 20)
    private String customerPhone;

    @Column(name = "customer_email", length = 255)
    private String customerEmail;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdByUser;

    @Column(name = "operational_notes", columnDefinition = "TEXT")
    private String operationalNotes;

    @Column(name = "external_platform_name", length = 100)
    private String externalPlatformName;

    @Column(name = "external_booking_reference", length = 100)
    private String externalBookingReference;

    @Column(name = "booking_reference", nullable = false, unique = true, length = 20)
    private String bookingReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "booking_source", nullable = false, length = 30)
    private BookingSource bookingSource = BookingSource.CUSTOMER_APP;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "price_snapshot_paise", nullable = false)
    private int priceSnapshotPaise;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pricing_rule_id")
    private PricingRule pricingRule;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", columnDefinition = "TEXT")
    private String cancellationReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_reason_code", length = 50)
    private CancellationReasonCode cancellationReasonCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by_user_id")
    private User cancelledByUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_outcome", nullable = false, length = 40)
    private BookingPaymentOutcome paymentOutcome = BookingPaymentOutcome.NONE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public BookingDetails() {}

    // ── Getters & Setters ─────────────────────────────────

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public InventoryReservation getReservation() { return reservation; }
    public void setReservation(InventoryReservation reservation) { this.reservation = reservation; }

    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }

    public User getCustomer() { return customer; }
    public void setCustomer(User customer) { this.customer = customer; }

    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }

    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }

    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }

    public User getCreatedByUser() { return createdByUser; }
    public void setCreatedByUser(User createdByUser) { this.createdByUser = createdByUser; }

    public String getOperationalNotes() { return operationalNotes; }
    public void setOperationalNotes(String operationalNotes) { this.operationalNotes = operationalNotes; }

    public String getExternalPlatformName() { return externalPlatformName; }
    public void setExternalPlatformName(String externalPlatformName) { this.externalPlatformName = externalPlatformName; }

    public String getExternalBookingReference() { return externalBookingReference; }
    public void setExternalBookingReference(String externalBookingReference) { this.externalBookingReference = externalBookingReference; }

    public String getBookingReference() { return bookingReference; }
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }

    public BookingSource getBookingSource() { return bookingSource; }
    public void setBookingSource(BookingSource bookingSource) { this.bookingSource = bookingSource; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public int getPriceSnapshotPaise() { return priceSnapshotPaise; }
    public void setPriceSnapshotPaise(int priceSnapshotPaise) { this.priceSnapshotPaise = priceSnapshotPaise; }

    public PricingRule getPricingRule() { return pricingRule; }
    public void setPricingRule(PricingRule pricingRule) { this.pricingRule = pricingRule; }

    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }

    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

    public CancellationReasonCode getCancellationReasonCode() { return cancellationReasonCode; }
    public void setCancellationReasonCode(CancellationReasonCode cancellationReasonCode) { this.cancellationReasonCode = cancellationReasonCode; }

    public User getCancelledByUser() { return cancelledByUser; }
    public void setCancelledByUser(User cancelledByUser) { this.cancelledByUser = cancelledByUser; }

    public BookingPaymentOutcome getPaymentOutcome() { return paymentOutcome; }
    public void setPaymentOutcome(BookingPaymentOutcome paymentOutcome) { this.paymentOutcome = paymentOutcome; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
