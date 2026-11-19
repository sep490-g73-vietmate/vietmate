package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A banner on one side of the home page (table ad_banners). Fixed fee and CPC price are copied at approval (UC145). */
@Entity
@Table(name = "ad_banners")
public class AdBanner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partner_id", nullable = false)
    private Long partnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "placement", nullable = false, length = 20)
    private AdEnums.Placement placement;

    /** Province / city where the banner shows (UC136); null = nationwide. */
    @Column(name = "target_province", length = 100)
    private String targetProvince;

    @Column(name = "terms_accepted_at", nullable = false)
    private LocalDateTime termsAcceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "image_path", nullable = false, length = 255)
    private String imagePath;

    @Column(name = "target_url", nullable = false, length = 500)
    private String targetUrl;

    @Column(name = "cpc_cap_per_cycle", nullable = false, precision = 12, scale = 0)
    private BigDecimal cpcCapPerCycle;

    @Column(name = "fixed_fee", precision = 12, scale = 0)
    private BigDecimal fixedFee;

    @Column(name = "cpc_price", precision = 12, scale = 0)
    private BigDecimal cpcPrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.BannerStatus status = AdEnums.BannerStatus.PENDING;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Column(name = "has_pending_change", nullable = false)
    private boolean hasPendingChange;

    @Column(name = "pending_title", length = 100)
    private String pendingTitle;

    @Column(name = "pending_image_path", length = 255)
    private String pendingImagePath;

    @Column(name = "pending_target_url", length = 500)
    private String pendingTargetUrl;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public String getTargetProvince() { return targetProvince; }
    public void setTargetProvince(String targetProvince) { this.targetProvince = targetProvince; }
    public LocalDateTime getTermsAcceptedAt() { return termsAcceptedAt; }
    public void setTermsAcceptedAt(LocalDateTime termsAcceptedAt) { this.termsAcceptedAt = termsAcceptedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPartnerId() { return partnerId; }
    public void setPartnerId(Long partnerId) { this.partnerId = partnerId; }
    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }
    public String getTargetUrl() { return targetUrl; }
    public void setTargetUrl(String targetUrl) { this.targetUrl = targetUrl; }
    public BigDecimal getCpcCapPerCycle() { return cpcCapPerCycle; }
    public void setCpcCapPerCycle(BigDecimal cpcCapPerCycle) { this.cpcCapPerCycle = cpcCapPerCycle; }
    public BigDecimal getFixedFee() { return fixedFee; }
    public void setFixedFee(BigDecimal fixedFee) { this.fixedFee = fixedFee; }
    public BigDecimal getCpcPrice() { return cpcPrice; }
    public void setCpcPrice(BigDecimal cpcPrice) { this.cpcPrice = cpcPrice; }
    public AdEnums.BannerStatus getStatus() { return status; }
    public void setStatus(AdEnums.BannerStatus status) { this.status = status; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public LocalDateTime getEndedAt() { return endedAt; }
    public void setEndedAt(LocalDateTime endedAt) { this.endedAt = endedAt; }
    public boolean isHasPendingChange() { return hasPendingChange; }
    public void setHasPendingChange(boolean hasPendingChange) { this.hasPendingChange = hasPendingChange; }
    public String getPendingTitle() { return pendingTitle; }
    public void setPendingTitle(String pendingTitle) { this.pendingTitle = pendingTitle; }
    public String getPendingImagePath() { return pendingImagePath; }
    public void setPendingImagePath(String pendingImagePath) { this.pendingImagePath = pendingImagePath; }
    public String getPendingTargetUrl() { return pendingTargetUrl; }
    public void setPendingTargetUrl(String pendingTargetUrl) { this.pendingTargetUrl = pendingTargetUrl; }
}
