package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** One of the 1 – 3 banners of a campaign (table ad_banners, BR-29). An edit of an approved banner waits for review (UC138). */
@Entity
@Table(name = "ad_banners")
public class AdBanner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "title", nullable = false, length = 60)
    private String title;

    @Column(name = "image_path", nullable = false, length = 255)
    private String imagePath;

    @Column(name = "target_url", nullable = false, length = 500)
    private String targetUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.BannerStatus status = AdEnums.BannerStatus.PENDING;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "has_pending_change", nullable = false)
    private boolean hasPendingChange;

    @Column(name = "pending_title", length = 60)
    private String pendingTitle;

    @Column(name = "pending_image_path", length = 255)
    private String pendingImagePath;

    @Column(name = "pending_target_url", length = 500)
    private String pendingTargetUrl;

    @Column(name = "last_shown_at")
    private LocalDateTime lastShownAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Puts the reviewed edit in place of the content that was running (UC145). */
    public void applyPendingChange() {
        if (pendingTitle != null) {
            title = pendingTitle;
        }
        if (pendingTargetUrl != null) {
            targetUrl = pendingTargetUrl;
        }
        if (pendingImagePath != null) {
            imagePath = pendingImagePath;
        }
        clearPendingChange();
    }

    public void clearPendingChange() {
        hasPendingChange = false;
        pendingTitle = null;
        pendingTargetUrl = null;
        pendingImagePath = null;
    }

    public boolean isLive() {
        return status != AdEnums.BannerStatus.REMOVED;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCampaignId() { return campaignId; }
    public void setCampaignId(Long campaignId) { this.campaignId = campaignId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }
    public String getTargetUrl() { return targetUrl; }
    public void setTargetUrl(String targetUrl) { this.targetUrl = targetUrl; }
    public AdEnums.BannerStatus getStatus() { return status; }
    public void setStatus(AdEnums.BannerStatus status) { this.status = status; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public boolean isHasPendingChange() { return hasPendingChange; }
    public void setHasPendingChange(boolean hasPendingChange) { this.hasPendingChange = hasPendingChange; }
    public String getPendingTitle() { return pendingTitle; }
    public void setPendingTitle(String pendingTitle) { this.pendingTitle = pendingTitle; }
    public String getPendingImagePath() { return pendingImagePath; }
    public void setPendingImagePath(String pendingImagePath) { this.pendingImagePath = pendingImagePath; }
    public String getPendingTargetUrl() { return pendingTargetUrl; }
    public void setPendingTargetUrl(String pendingTargetUrl) { this.pendingTargetUrl = pendingTargetUrl; }
    public LocalDateTime getLastShownAt() { return lastShownAt; }
    public void setLastShownAt(LocalDateTime lastShownAt) { this.lastShownAt = lastShownAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
