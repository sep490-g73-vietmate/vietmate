package com.vietmate.community.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class CommentViewDto {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy");

    private Long id;
    private Long postId;
    private Long authorId;
    private String authorName;
    private String authorAvatar;
    private String authorInitials;
    private String authorRoleLabel;
    private boolean authorOwner;
    private String content;
    private LocalDateTime createdAt;
    private String formattedTime;
    private boolean canManage;

    public CommentViewDto() {
    }

    public CommentViewDto(Long id,
                          Long postId,
                          Long authorId,
                          String authorName,
                          String authorAvatar,
                          String authorInitials,
                          String authorRoleLabel,
                          boolean authorOwner,
                          String content,
                          LocalDateTime createdAt,
                          boolean canManage) {
        this.id = id;
        this.postId = postId;
        this.authorId = authorId;
        this.authorName = authorName;
        this.authorAvatar = authorAvatar;
        this.authorInitials = authorInitials;
        this.authorRoleLabel = authorRoleLabel;
        this.authorOwner = authorOwner;
        this.content = content;
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(DATE_TIME_FORMATTER) : "";
        this.canManage = canManage;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPostId() {
        return postId;
    }

    public void setPostId(Long postId) {
        this.postId = postId;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public void setAuthorId(Long authorId) {
        this.authorId = authorId;
    }

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public String getAuthorAvatar() {
        return authorAvatar;
    }

    public void setAuthorAvatar(String authorAvatar) {
        this.authorAvatar = authorAvatar;
    }

    public String getAuthorInitials() {
        return authorInitials;
    }

    public void setAuthorInitials(String authorInitials) {
        this.authorInitials = authorInitials;
    }

    public String getAuthorRoleLabel() {
        return authorRoleLabel;
    }

    public void setAuthorRoleLabel(String authorRoleLabel) {
        this.authorRoleLabel = authorRoleLabel;
    }

    public boolean isAuthorOwner() {
        return authorOwner;
    }

    public void setAuthorOwner(boolean authorOwner) {
        this.authorOwner = authorOwner;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(DATE_TIME_FORMATTER) : "";
    }

    public String getFormattedTime() {
        return formattedTime;
    }

    public void setFormattedTime(String formattedTime) {
        this.formattedTime = formattedTime;
    }

    public boolean isCanManage() {
        return canManage;
    }

    public void setCanManage(boolean canManage) {
        this.canManage = canManage;
    }
}

