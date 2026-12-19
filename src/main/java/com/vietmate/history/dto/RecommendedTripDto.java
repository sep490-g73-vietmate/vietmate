package com.vietmate.history.dto;

import com.vietmate.history.entity.RecommendedTripStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class RecommendedTripDto {
    private Long id;
    private Long tripId;
    private Long sharedBy;
    private String sharedByName;
    private String sharedByAvatar;
    private String title;
    private String summary;
    private RecommendedTripStatus status;
    private String destination;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal budget;
    private Byte partySize;
    private LocalDateTime createdAt;
    private String durationLabel;
    /** Written by VietMate (sample itinerary), not shared by a traveller after a real trip. */
    private boolean official;
    private Integer dayCount;
    private Integer nightCount;

    public RecommendedTripDto() {
    }

    public RecommendedTripDto(Long id, Long tripId, Long sharedBy, String sharedByName, String sharedByAvatar,
                              String title, String summary, RecommendedTripStatus status, String destination,
                              LocalDate startDate, LocalDate endDate, BigDecimal budget, Byte partySize,
                              LocalDateTime createdAt, String durationLabel) {
        this.id = id;
        this.tripId = tripId;
        this.sharedBy = sharedBy;
        this.sharedByName = sharedByName;
        this.sharedByAvatar = sharedByAvatar;
        this.title = title;
        this.summary = summary;
        this.status = status;
        this.destination = destination;
        this.startDate = startDate;
        this.endDate = endDate;
        this.budget = budget;
        this.partySize = partySize;
        this.createdAt = createdAt;
        this.durationLabel = durationLabel;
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

    public Long getSharedBy() {
        return sharedBy;
    }

    public void setSharedBy(Long sharedBy) {
        this.sharedBy = sharedBy;
    }

    public String getSharedByName() {
        return sharedByName;
    }

    public void setSharedByName(String sharedByName) {
        this.sharedByName = sharedByName;
    }

    public String getSharedByAvatar() {
        return sharedByAvatar;
    }

    public void setSharedByAvatar(String sharedByAvatar) {
        this.sharedByAvatar = sharedByAvatar;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public RecommendedTripStatus getStatus() {
        return status;
    }

    public void setStatus(RecommendedTripStatus status) {
        this.status = status;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isOfficial() {
        return official;
    }

    public void setOfficial(boolean official) {
        this.official = official;
    }

    public Integer getDayCount() {
        return dayCount;
    }

    public void setDayCount(Integer dayCount) {
        this.dayCount = dayCount;
    }

    public Integer getNightCount() {
        return nightCount;
    }

    public void setNightCount(Integer nightCount) {
        this.nightCount = nightCount;
    }

    public String getDurationLabel() {
        return durationLabel;
    }

    public void setDurationLabel(String durationLabel) {
        this.durationLabel = durationLabel;
    }

    public String getOwnerName() {
        return sharedByName;
    }

    public String getOwnerAvatarUrl() {
        return sharedByAvatar;
    }
}
