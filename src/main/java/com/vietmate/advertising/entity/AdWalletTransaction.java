package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One line of a partner's wallet ledger; rows are only added, never changed (table ad_wallet_transactions, BR-27). */
@Entity
@Table(name = "ad_wallet_transactions")
public class AdWalletTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private Long partnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20, updatable = false)
    private AdEnums.TransactionType type;

    @Column(name = "amount", nullable = false, precision = 12, scale = 0, updatable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 12, scale = 0, updatable = false)
    private BigDecimal balanceAfter;

    @Column(name = "topup_id", updatable = false)
    private Long topUpId;

    @Column(name = "click_id", updatable = false)
    private Long clickId;

    @Column(name = "dispute_id", updatable = false)
    private Long disputeId;

    @Column(name = "note", length = 500, updatable = false)
    private String note;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected AdWalletTransaction() {
    }

    public AdWalletTransaction(Long partnerId, AdEnums.TransactionType type, BigDecimal amount, BigDecimal balanceAfter,
                               LocalDateTime createdAt) {
        this.partnerId = partnerId;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.createdAt = createdAt;
    }

    public AdWalletTransaction topUp(Long id) { this.topUpId = id; return this; }
    public AdWalletTransaction click(Long id) { this.clickId = id; return this; }
    public AdWalletTransaction dispute(Long id) { this.disputeId = id; return this; }
    public AdWalletTransaction note(String text) { this.note = text; return this; }
    public AdWalletTransaction by(Long userId) { this.createdBy = userId; return this; }

    public Long getId() { return id; }
    public Long getPartnerId() { return partnerId; }
    public AdEnums.TransactionType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public Long getTopUpId() { return topUpId; }
    public Long getClickId() { return clickId; }
    public Long getDisputeId() { return disputeId; }
    public String getNote() { return note; }
    public Long getCreatedBy() { return createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
