package com.vietmate.history.dto;

import java.time.LocalDateTime;

public class CompanionReviewDto {
    private Long id;
    private Long tripId;
    private Long reviewerId;
    private String reviewerName;
    private String reviewerAvatar;
    private Long revieweeId;
    private String revieweeName;
    private String revieweeAvatar;
    private boolean isRevieweeOwner;
    private Byte rating;
    private Byte criteriaScore;
    private String comment;
    private LocalDateTime createdAt;
    private boolean hasReviewed;

    public CompanionReviewDto() {
    }

    public CompanionReviewDto(Long id, Long tripId, Long reviewerId, String reviewerName, String reviewerAvatar,
                              Long revieweeId, String revieweeName, String revieweeAvatar, boolean isRevieweeOwner,
                              Byte rating, Byte criteriaScore, String comment, LocalDateTime createdAt,
                              boolean hasReviewed) {
        this.id = id;
        this.tripId = tripId;
        this.reviewerId = reviewerId;
        this.reviewerName = reviewerName;
        this.reviewerAvatar = reviewerAvatar;
        this.revieweeId = revieweeId;
        this.revieweeName = revieweeName;
        this.revieweeAvatar = revieweeAvatar;
        this.isRevieweeOwner = isRevieweeOwner;
        this.rating = rating;
        this.criteriaScore = criteriaScore;
        this.comment = comment;
        this.createdAt = createdAt;
        this.hasReviewed = hasReviewed;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTripId() {
        return tripId;
    }

    public void setTripId(Long tripId) {
        this.tripId = tripId;
    }

    public Long getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(Long reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getReviewerName() {
        return reviewerName;
    }

    public void setReviewerName(String reviewerName) {
        this.reviewerName = reviewerName;
    }

    public String getReviewerAvatar() {
        return reviewerAvatar;
    }

    public void setReviewerAvatar(String reviewerAvatar) {
        this.reviewerAvatar = reviewerAvatar;
    }

    public Long getRevieweeId() {
        return revieweeId;
    }

    public void setRevieweeId(Long revieweeId) {
        this.revieweeId = revieweeId;
    }

    public String getRevieweeName() {
        return revieweeName;
    }

    public void setRevieweeName(String revieweeName) {
        this.revieweeName = revieweeName;
    }

    public String getRevieweeAvatar() {
        return revieweeAvatar;
    }

    public void setRevieweeAvatar(String revieweeAvatar) {
        this.revieweeAvatar = revieweeAvatar;
    }

    public boolean isRevieweeOwner() {
        return isRevieweeOwner;
    }

    public void setRevieweeOwner(boolean revieweeOwner) {
        isRevieweeOwner = revieweeOwner;
    }

    public Byte getRating() {
        return rating;
    }

    public void setRating(Byte rating) {
        this.rating = rating;
    }

    public Byte getCriteriaScore() {
        return criteriaScore;
    }

    public void setCriteriaScore(Byte criteriaScore) {
        this.criteriaScore = criteriaScore;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isHasReviewed() {
        return hasReviewed;
    }

    public void setHasReviewed(boolean hasReviewed) {
        this.hasReviewed = hasReviewed;
    }

    public String getRevieweeAvatarUrl() {
        return revieweeAvatar;
    }

    public String getReviewerAvatarUrl() {
        return reviewerAvatar;
    }
}
