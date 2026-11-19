package com.vietmate.history.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class TripHistoryDto {
    private Long tripId;
    private String title;
    private String destination;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal budget;
    private Byte partySize;
    private long memberCount;
    private boolean isOwner;
    private boolean isSharedRecommended;
    private long reviewCount;
    private String durationLabel;

    public TripHistoryDto() {
    }

    public TripHistoryDto(Long tripId, String title, String destination, LocalDate startDate, LocalDate endDate,
                          BigDecimal budget, Byte partySize, long memberCount, boolean isOwner,
                          boolean isSharedRecommended, long reviewCount, String durationLabel) {
        this.tripId = tripId;
        this.title = title;
        this.destination = destination;
        this.startDate = startDate;
        this.endDate = endDate;
        this.budget = budget;
        this.partySize = partySize;
        this.memberCount = memberCount;
        this.isOwner = isOwner;
        this.isSharedRecommended = isSharedRecommended;
        this.reviewCount = reviewCount;
        this.durationLabel = durationLabel;
    }

    public Long getTripId() {
        return tripId;
    }

    public Long getId() {
        return tripId;
    }

    public void setTripId(Long tripId) {
        this.tripId = tripId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public void setBudget(BigDecimal budget) {
        this.budget = budget;
    }

    public Byte getPartySize() {
        return partySize;
    }

    public void setPartySize(Byte partySize) {
        this.partySize = partySize;
    }

    public long getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(long memberCount) {
        this.memberCount = memberCount;
    }

    public boolean isOwner() {
        return isOwner;
    }

    public void setOwner(boolean owner) {
        isOwner = owner;
    }

    public boolean isSharedRecommended() {
        return isSharedRecommended;
    }

    public void setSharedRecommended(boolean sharedRecommended) {
        isSharedRecommended = sharedRecommended;
    }

    public long getReviewCount() {
        return reviewCount;
    }

    public void setReviewCount(long reviewCount) {
        this.reviewCount = reviewCount;
    }

    public String getDurationLabel() {
        return durationLabel;
    }

    public void setDurationLabel(String durationLabel) {
        this.durationLabel = durationLabel;
    }
}
