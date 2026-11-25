package com.vietmate.ai.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_itinerary_ratings")
public class AiItineraryRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "overall_stars", nullable = false)
    private Byte overallStars;

    @Column(name = "route_stars", nullable = false)
    private Byte routeStars;

    @Column(name = "budget_stars", nullable = false)
    private Byte budgetStars;

    @Column(name = "interest_stars", nullable = false)
    private Byte interestStars;

    @Column(name = "feedback_tags", length = 200)
    private String feedbackTags;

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
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Byte getOverallStars() { return overallStars; }
    public void setOverallStars(Byte overallStars) { this.overallStars = overallStars; }
    public Byte getRouteStars() { return routeStars; }
    public void setRouteStars(Byte routeStars) { this.routeStars = routeStars; }
    public Byte getBudgetStars() { return budgetStars; }
    public void setBudgetStars(Byte budgetStars) { this.budgetStars = budgetStars; }
    public Byte getInterestStars() { return interestStars; }
    public void setInterestStars(Byte interestStars) { this.interestStars = interestStars; }
    public String getFeedbackTags() { return feedbackTags; }
    public void setFeedbackTags(String feedbackTags) { this.feedbackTags = feedbackTags; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getRewardedCoins() { return rewardedCoins; }
    public void setRewardedCoins(Integer rewardedCoins) { this.rewardedCoins = rewardedCoins; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
