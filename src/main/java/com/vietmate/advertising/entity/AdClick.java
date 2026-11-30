package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A click on a banner, valid and charged or not (table ad_clicks, BR-31). Only hashes of the session and address are kept. */
@Entity
@Table(name = "ad_clicks")
public class AdClick {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "banner_id", nullable = false, updatable = false)
    private Long bannerId;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "impression_id", updatable = false)
    private Long impressionId;

    @Column(name = "session_hash", nullable = false, length = 64, updatable = false)
    private String sessionHash;

    @Column(name = "ip_hash", nullable = false, length = 64, updatable = false)
    private String ipHash;

    @Column(name = "clicked_at", nullable = false, updatable = false)
    private LocalDateTime clickedAt;

    @Column(name = "is_valid", nullable = false, updatable = false)
    private boolean valid;

    @Enumerated(EnumType.STRING)
    @Column(name = "invalid_reason", length = 20, updatable = false)
    private AdEnums.InvalidReason invalidReason;

    @Column(name = "charged_amount", nullable = false, precision = 12, scale = 0, updatable = false)
    private BigDecimal chargedAmount = BigDecimal.ZERO;

    public AdClick() {
    }

    public AdClick(Long bannerId, Long campaignId, Long impressionId, String sessionHash, String ipHash, LocalDateTime clickedAt) {
        this.bannerId = bannerId;
        this.campaignId = campaignId;
        this.impressionId = impressionId;
        this.sessionHash = sessionHash;
        this.ipHash = ipHash;
        this.clickedAt = clickedAt;
    }

    public void markValid(BigDecimal charge) {
        valid = true;
        invalidReason = null;
        chargedAmount = charge;
    }

    public void markInvalid(AdEnums.InvalidReason reason) {
        valid = false;
        invalidReason = reason;
        chargedAmount = BigDecimal.ZERO;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBannerId() { return bannerId; }
    public Long getCampaignId() { return campaignId; }
    public Long getImpressionId() { return impressionId; }
    public String getSessionHash() { return sessionHash; }
    public String getIpHash() { return ipHash; }
    public LocalDateTime getClickedAt() { return clickedAt; }
    public boolean isValid() { return valid; }
    public AdEnums.InvalidReason getInvalidReason() { return invalidReason; }
    public BigDecimal getChargedAmount() { return chargedAmount; }
}
