package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One 30-day billing cycle of a banner (table ad_statements, UC141). */
@Entity
@Table(name = "ad_statements")
public class AdStatement {

    public static final int CYCLE_DAYS = 30;
    public static final int PAYMENT_DAYS = 7;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "banner_id", nullable = false)
    private Long bannerId;

    @Column(name = "cycle_no", nullable = false)
    private int cycleNo;

    @Column(name = "cycle_start", nullable = false)
    private LocalDateTime cycleStart;

    @Column(name = "cycle_end", nullable = false)
    private LocalDateTime cycleEnd;

    @Column(name = "fixed_fee", nullable = false, precision = 12, scale = 0)
    private BigDecimal fixedFee;

    @Column(name = "valid_clicks", nullable = false)
    private int validClicks;

    @Column(name = "cpc_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal cpcAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.StatementStatus status = AdEnums.StatementStatus.OPEN;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    public AdStatement() {
    }

    /** Opens a cycle: exactly 30 days, the fixed fee is owed in full from the start. */
    public static AdStatement open(Long bannerId, int cycleNo, LocalDateTime start, BigDecimal fixedFee) {
        AdStatement s = new AdStatement();
        s.bannerId = bannerId;
        s.cycleNo = cycleNo;
        s.cycleStart = start;
        s.cycleEnd = start.plusDays(CYCLE_DAYS);
        s.fixedFee = fixedFee;
        s.totalAmount = fixedFee;
        return s;
    }

    /** Final totals when the cycle closes: valid clicks x CPC price, at most the cap; due 7 days after the end. */
    public void close(LocalDateTime end, BigDecimal cpcPrice, BigDecimal cap) {
        BigDecimal cpc = cpcPrice == null ? BigDecimal.ZERO : cpcPrice.multiply(BigDecimal.valueOf(validClicks));
        if (cap != null && cpc.compareTo(cap) > 0) {
            cpc = cap;
        }
        cycleEnd = end;
        cpcAmount = cpc;
        totalAmount = fixedFee.add(cpc);
        dueAt = end.plusDays(PAYMENT_DAYS);
        status = AdEnums.StatementStatus.UNPAID;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBannerId() { return bannerId; }
    public int getCycleNo() { return cycleNo; }
    public LocalDateTime getCycleStart() { return cycleStart; }
    public LocalDateTime getCycleEnd() { return cycleEnd; }
    public void setCycleEnd(LocalDateTime cycleEnd) { this.cycleEnd = cycleEnd; }
    public BigDecimal getFixedFee() { return fixedFee; }
    public int getValidClicks() { return validClicks; }
    public void setValidClicks(int validClicks) { this.validClicks = validClicks; }
    public BigDecimal getCpcAmount() { return cpcAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public LocalDateTime getDueAt() { return dueAt; }
    public void setDueAt(LocalDateTime dueAt) { this.dueAt = dueAt; }
    public AdEnums.StatementStatus getStatus() { return status; }
    public void setStatus(AdEnums.StatementStatus status) { this.status = status; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
}
