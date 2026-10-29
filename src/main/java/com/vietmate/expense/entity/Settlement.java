package com.vietmate.expense.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Money a debtor gives a creditor to settle the balances (table settlements, GBR-23).
 * The debtor marks it as sent (UC099, PENDING); only the creditor confirms it (UC100, DR-49).
 */
@Entity
@Table(name = "settlements")
public class Settlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "debtor_id", nullable = false)
    private Long debtorId;

    @Column(name = "creditor_id", nullable = false)
    private Long creditorId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Settlement() {
    }

    public Settlement(Long tripId, Long debtorId, Long creditorId, BigDecimal amount) {
        this.tripId = tripId;
        this.debtorId = debtorId;
        this.creditorId = creditorId;
        this.amount = amount;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (sentAt == null) {
            sentAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public void confirm(LocalDateTime at) {
        this.status = PaymentStatus.CONFIRMED;
        this.confirmedAt = at;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Long getDebtorId() { return debtorId; }
    public Long getCreditorId() { return creditorId; }
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public LocalDateTime getSentAt() { return sentAt; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
