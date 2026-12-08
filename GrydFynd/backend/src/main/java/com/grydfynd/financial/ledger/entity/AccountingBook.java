package com.grydfynd.financial.ledger.entity;

import com.grydfynd.financial.ledger.enums.AccountingBookType;
import com.grydfynd.tenant.entity.Tenant;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounting_books")
public class AccountingBook {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "book_code", nullable = false, unique = true, length = 60)
    private String bookCode;

    @Column(name = "book_name", nullable = false, length = 150)
    private String bookName;

    @Enumerated(EnumType.STRING)
    @Column(name = "book_type", nullable = false, length = 30)
    private AccountingBookType bookType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id")
    private Tenant tenant;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public AccountingBook() {}

    public UUID getId() { return id; }
    public String getBookCode() { return bookCode; }
    public void setBookCode(String bookCode) { this.bookCode = bookCode; }
    public String getBookName() { return bookName; }
    public void setBookName(String bookName) { this.bookName = bookName; }
    public AccountingBookType getBookType() { return bookType; }
    public void setBookType(AccountingBookType bookType) { this.bookType = bookType; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
