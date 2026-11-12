package com.vietmate.community.dto;

import java.util.ArrayList;
import java.util.List;

public class FeedPageViewDto {

    private Long tripId;
    private String tripTitle;
    private String destination;
    private String dateRangeLabel;
    private String statusCode;
    private String statusLabel;
    private int partySize;
    private int activeMemberCount;
    private int albumPhotoCount;
    private Long currentUserId;
    private String currentUserName;
    private String currentUserEmail;
    private String currentUserAvatar;
    private String currentUserInitials;
    private String currentUserRoleLabel;
    private boolean currentUserOwner;
    private List<ChatMemberViewDto> members = new ArrayList<>();
    private List<PostViewDto> posts = new ArrayList<>();

    public FeedPageViewDto() {
    }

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

    public int getPartySize() {
        return partySize;
    }

    public void setPartySize(int partySize) {
        this.partySize = partySize;
    }

    public int getActiveMemberCount() {
        return activeMemberCount;
    }

    public void setActiveMemberCount(int activeMemberCount) {
        this.activeMemberCount = activeMemberCount;
    }

    public int getAlbumPhotoCount() {
        return albumPhotoCount;
    }

    public void setAlbumPhotoCount(int albumPhotoCount) {
        this.albumPhotoCount = albumPhotoCount;
    }

    public Long getCurrentUserId() {
        return currentUserId;
    }

    public void setCurrentUserId(Long currentUserId) {
        this.currentUserId = currentUserId;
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

    public String getCurrentUserAvatar() {
        return currentUserAvatar;
    }

    public void setCurrentUserAvatar(String currentUserAvatar) {
        this.currentUserAvatar = currentUserAvatar;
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

    public boolean isCurrentUserOwner() {
        return currentUserOwner;
    }

    public void setCurrentUserOwner(boolean currentUserOwner) {
        this.currentUserOwner = currentUserOwner;
    }

    public List<ChatMemberViewDto> getMembers() {
        return members;
    }

    public void setMembers(List<ChatMemberViewDto> members) {
        this.members = members != null ? members : new ArrayList<>();
    }

    public List<PostViewDto> getPosts() {
        return posts;
    }

    public void setPosts(List<PostViewDto> posts) {
        this.posts = posts != null ? posts : new ArrayList<>();
    }
}

