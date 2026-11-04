package com.vietmate.groupplan.dto;

import java.util.Collections;
import java.util.List;

/**
 * View model for SCR-27 Activity Suggestions (UC070, UC112, UC113).
 */
public class SuggestionPageViewDto {

    private Long tripId;
    private String tripTitle;
    private String destination;
    private String dateRangeLabel;
    private String statusCode;
    private String statusLabel;
    private boolean completed;
    private boolean owner;
    private String ownerName;
    private String currentUserName;
    private String currentUserEmail;
    private String currentUserInitials;
    private String currentUserRoleLabel;
    private int activeMemberCount;
    private int partySize;
    private long totalCount;
    private long pendingCount;
    private long acceptedCount;
    private long rejectedCount;
    private List<SuggestionMemberViewDto> members = Collections.emptyList();
    private List<SuggestionDayOptionDto> days = Collections.emptyList();
    private List<SuggestionItemViewDto> suggestions = Collections.emptyList();

    public Long getTripId() {
        return tripId;
    }

    public void setTripId(Long tripId) {
        this.tripId = tripId;
    }

    public String getTripTitle() {
        return tripTitle;
    }

    public void setTripTitle(String tripTitle) {
        this.tripTitle = tripTitle;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getDateRangeLabel() {
        return dateRangeLabel;
    }

    public void setDateRangeLabel(String dateRangeLabel) {
        this.dateRangeLabel = dateRangeLabel;
    }

    public String getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(String statusCode) {
        this.statusCode = statusCode;
    }

    public String getStatusLabel() {
        return statusLabel;
    }

    public void setStatusLabel(String statusLabel) {
        this.statusLabel = statusLabel;
    }

    public boolean isCompleted() {
        return completed;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
    }

    public boolean isOwner() {
        return owner;
    }

    public void setOwner(boolean owner) {
        this.owner = owner;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public String getCurrentUserName() {
        return currentUserName;
    }

    public void setCurrentUserName(String currentUserName) {
        this.currentUserName = currentUserName;
    }

    public String getCurrentUserEmail() {
        return currentUserEmail;
    }

    public void setCurrentUserEmail(String currentUserEmail) {
        this.currentUserEmail = currentUserEmail;
    }

    public String getCurrentUserInitials() {
        return currentUserInitials;
    }

    public void setCurrentUserInitials(String currentUserInitials) {
        this.currentUserInitials = currentUserInitials;
    }

    public String getCurrentUserRoleLabel() {
        return currentUserRoleLabel;
    }

    public void setCurrentUserRoleLabel(String currentUserRoleLabel) {
        this.currentUserRoleLabel = currentUserRoleLabel;
    }

    public int getActiveMemberCount() {
        return activeMemberCount;
    }

    public void setActiveMemberCount(int activeMemberCount) {
        this.activeMemberCount = activeMemberCount;
    }

    public int getPartySize() {
        return partySize;
    }

    public void setPartySize(int partySize) {
        this.partySize = partySize;
    }

    public long getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(long totalCount) {
        this.totalCount = totalCount;
    }

    public long getPendingCount() {
        return pendingCount;
    }

    public void setPendingCount(long pendingCount) {
        this.pendingCount = pendingCount;
    }

    public long getAcceptedCount() {
        return acceptedCount;
    }

    public void setAcceptedCount(long acceptedCount) {
        this.acceptedCount = acceptedCount;
    }

    public long getRejectedCount() {
        return rejectedCount;
    }

    public void setRejectedCount(long rejectedCount) {
        this.rejectedCount = rejectedCount;
    }

    public List<SuggestionMemberViewDto> getMembers() {
        return members;
    }

    public void setMembers(List<SuggestionMemberViewDto> members) {
        this.members = members != null ? members : Collections.emptyList();
    }

    public List<SuggestionDayOptionDto> getDays() {
        return days;
    }

    public void setDays(List<SuggestionDayOptionDto> days) {
        this.days = days != null ? days : Collections.emptyList();
    }

    public List<SuggestionItemViewDto> getSuggestions() {
        return suggestions;
    }

    public void setSuggestions(List<SuggestionItemViewDto> suggestions) {
        this.suggestions = suggestions != null ? suggestions : Collections.emptyList();
    }
}

