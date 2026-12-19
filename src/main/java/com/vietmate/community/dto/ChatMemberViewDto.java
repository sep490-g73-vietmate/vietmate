package com.vietmate.community.dto;

public class ChatMemberViewDto {

    private Long userId;
    private String fullName;
    private String username;
    private String avatarUrl;
    private String initials;
    private boolean owner;
    private boolean currentUser;
    private boolean verified;
    private String roleLabel;

    public ChatMemberViewDto() {
    }

    public ChatMemberViewDto(Long userId,
                             String fullName,
                             String username,
                             String avatarUrl,
                             String initials,
                             boolean owner,
                             boolean currentUser,
                             boolean verified,
                             String roleLabel) {
        this.userId = userId;
        this.fullName = fullName;
        this.username = username;
        this.avatarUrl = avatarUrl;
        this.initials = initials;
        this.owner = owner;
        this.currentUser = currentUser;
        this.verified = verified;
        this.roleLabel = roleLabel;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public String getInitials() {
        return initials;
    }

    public void setInitials(String initials) {
        this.initials = initials;
    }

    public boolean isOwner() {
        return owner;
    }

    public void setOwner(boolean owner) {
        this.owner = owner;
    }

    public boolean isCurrentUser() {
        return currentUser;
    }

    public void setCurrentUser(boolean currentUser) {
        this.currentUser = currentUser;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public String getRoleLabel() {
        return roleLabel;
    }

    public void setRoleLabel(String roleLabel) {
        this.roleLabel = roleLabel;
    }
}
