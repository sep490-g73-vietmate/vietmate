package com.vietmate.ai.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_place_reviews")
public class AiPlaceReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "activity_id")
    private Long activityId;

    @Column(name = "google_place_id", nullable = false, length = 100)
    private String googlePlaceId;

    @Column(name = "place_name", nullable = false, length = 200)
    private String placeName;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "stars", nullable = false)
    private Byte stars;

    @Column(name = "actual_cost_per_head", precision = 12, scale = 0)
    private BigDecimal actualCostPerHead;

    @Column(name = "actual_visit_minutes")
    private Short actualVisitMinutes;

    @Column(name = "comment", nullable = false, length = 1000)
    private String comment;

    @Column(name = "rewarded_coins", nullable = false)
    private Integer rewardedCoins = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public void setTripId(Long tripId) { this.tripId = tripId; }
    public Long getActivityId() { return activityId; }
    public void setActivityId(Long activityId) { this.activityId = activityId; }
    public String getGooglePlaceId() { return googlePlaceId; }
    public void setGooglePlaceId(String googlePlaceId) { this.googlePlaceId = googlePlaceId; }
    public String getPlaceName() { return placeName; }
    public void setPlaceName(String placeName) { this.placeName = placeName; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Byte getStars() { return stars; }
    public void setStars(Byte stars) { this.stars = stars; }
    public BigDecimal getActualCostPerHead() { return actualCostPerHead; }
    public void setActualCostPerHead(BigDecimal actualCostPerHead) { this.actualCostPerHead = actualCostPerHead; }
    public Short getActualVisitMinutes() { return actualVisitMinutes; }
    public void setActualVisitMinutes(Short actualVisitMinutes) { this.actualVisitMinutes = actualVisitMinutes; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getRewardedCoins() { return rewardedCoins; }
    public void setRewardedCoins(Integer rewardedCoins) { this.rewardedCoins = rewardedCoins; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
