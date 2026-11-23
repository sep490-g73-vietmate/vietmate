package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A banner shown on a page; its signed token must come back with the click (table ad_impressions, BR-30, BR-31). */
@Entity
@Table(name = "ad_impressions")
public class AdImpression {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "banner_id", nullable = false, updatable = false)
    private Long bannerId;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Enumerated(EnumType.STRING)
    @Column(name = "page", nullable = false, length = 30, updatable = false)
    private AdEnums.AdPage page;

    @Column(name = "province", length = 100, updatable = false)
    private String province;

    @Column(name = "session_hash", nullable = false, length = 64, updatable = false)
    private String sessionHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public AdImpression() {
    }

    public AdImpression(Long bannerId, Long campaignId, AdEnums.AdPage page, String province, String sessionHash, LocalDateTime createdAt) {
        this.bannerId = bannerId;
        this.campaignId = campaignId;
        this.page = page;
        this.province = province;
        this.sessionHash = sessionHash;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBannerId() { return bannerId; }
    public Long getCampaignId() { return campaignId; }
    public AdEnums.AdPage getPage() { return page; }
    public String getProvince() { return province; }
    public String getSessionHash() { return sessionHash; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
