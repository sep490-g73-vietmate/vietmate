package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A campaign of a partner: where, when and with what budget its banners are shown (table ad_campaigns, UC136 – UC140, BR-29). */
@Entity
@Table(name = "ad_campaigns")
public class AdCampaign {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private Long partnerId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "placement", nullable = false, length = 20)
    private AdEnums.Placement placement;

    /** Null = nationwide; always null on the home page. */
    @Column(name = "target_province", length = 100)
    private String targetProvince;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "daily_budget", nullable = false, precision = 12, scale = 0)
    private BigDecimal dailyBudget;

    @Column(name = "total_budget", precision = 12, scale = 0)
    private BigDecimal totalBudget;

    @Column(name = "spent_today", nullable = false, precision = 12, scale = 0)
    private BigDecimal spentToday = BigDecimal.ZERO;

    @Column(name = "spent_date")
    private LocalDate spentDate;

    @Column(name = "spent_total", nullable = false, precision = 12, scale = 0)
    private BigDecimal spentTotal = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.CampaignStatus status = AdEnums.CampaignStatus.PENDING;

    @Column(name = "suspended_reason", length = 500)
    private String suspendedReason;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Amount spent on {@code today}; a value saved on another day counts as 0 (JOB-08 resets it at 00:00). */
    public BigDecimal spentOn(LocalDate today) {
        return today.equals(spentDate) ? spentToday : BigDecimal.ZERO;
    }

    /** Adds a click charge to the spending of the day and of the campaign (BR-31). */
    public void addSpend(BigDecimal amount, LocalDate today) {
        spentToday = spentOn(today).add(amount);
        spentDate = today;
        spentTotal = spentTotal.add(amount);
    }

    public boolean runsOn(LocalDate day) {
        return !day.isBefore(startDate) && (endDate == null || !day.isAfter(endDate));
    }

    /** Can still be changed or cancelled by the partner. */
    public boolean isOpen() {
        return status != AdEnums.CampaignStatus.CANCELLED;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPartnerId() { return partnerId; }
    public void setPartnerId(Long partnerId) { this.partnerId = partnerId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public String getTargetProvince() { return targetProvince; }
    public void setTargetProvince(String targetProvince) { this.targetProvince = targetProvince; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getDailyBudget() { return dailyBudget; }
    public void setDailyBudget(BigDecimal dailyBudget) { this.dailyBudget = dailyBudget; }
    public BigDecimal getTotalBudget() { return totalBudget; }
    public void setTotalBudget(BigDecimal totalBudget) { this.totalBudget = totalBudget; }
    public BigDecimal getSpentToday() { return spentToday; }
    public void setSpentToday(BigDecimal spentToday) { this.spentToday = spentToday; }
    public LocalDate getSpentDate() { return spentDate; }
    public void setSpentDate(LocalDate spentDate) { this.spentDate = spentDate; }
    public BigDecimal getSpentTotal() { return spentTotal; }
    public void setSpentTotal(BigDecimal spentTotal) { this.spentTotal = spentTotal; }
    public AdEnums.CampaignStatus getStatus() { return status; }
    public void setStatus(AdEnums.CampaignStatus status) { this.status = status; }
    public String getSuspendedReason() { return suspendedReason; }
    public void setSuspendedReason(String suspendedReason) { this.suspendedReason = suspendedReason; }
    public LocalDateTime getActivatedAt() { return activatedAt; }
    public void setActivatedAt(LocalDateTime activatedAt) { this.activatedAt = activatedAt; }
    public LocalDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(LocalDateTime endedAt) { this.endedAt = endedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
