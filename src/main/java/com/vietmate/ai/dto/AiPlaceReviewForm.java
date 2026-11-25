package com.vietmate.ai.dto;

import java.math.BigDecimal;

public class AiPlaceReviewForm {

    private Long tripId;
    private Long activityId;
    private String googlePlaceId;
    private String placeName;
    private int stars = 5;
    private BigDecimal actualCostPerHead;
    private Integer actualVisitMinutes;
    private String comment;

    public Long getTripId() { return tripId; }
    public void setTripId(Long tripId) { this.tripId = tripId; }
    public Long getActivityId() { return activityId; }
    public void setActivityId(Long activityId) { this.activityId = activityId; }
    public String getGooglePlaceId() { return googlePlaceId; }
    public void setGooglePlaceId(String googlePlaceId) { this.googlePlaceId = googlePlaceId; }
    public String getPlaceName() { return placeName; }
    public void setPlaceName(String placeName) { this.placeName = placeName; }
    public int getStars() { return stars; }
    public void setStars(int stars) { this.stars = stars; }
    public BigDecimal getActualCostPerHead() { return actualCostPerHead; }
    public void setActualCostPerHead(BigDecimal actualCostPerHead) { this.actualCostPerHead = actualCostPerHead; }
    public Integer getActualVisitMinutes() { return actualVisitMinutes; }
    public void setActualVisitMinutes(Integer actualVisitMinutes) { this.actualVisitMinutes = actualVisitMinutes; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
