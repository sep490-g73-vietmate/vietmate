package com.vietmate.community.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class PostViewDto {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy");

    private Long id;
    private Long tripId;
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
    private List<PhotoViewDto> photos = new ArrayList<>();
    private List<CommentViewDto> comments = new ArrayList<>();

    public PostViewDto() {
    }

    public PostViewDto(Long id,
                       Long tripId,
                       Long authorId,
                       String authorName,
                       String authorAvatar,
                       String authorInitials,
                       String authorRoleLabel,
                       boolean authorOwner,
                       String content,
                       LocalDateTime createdAt,
                       boolean canManage,
                       List<PhotoViewDto> photos,
                       List<CommentViewDto> comments) {
        this.id = id;
        this.tripId = tripId;
        this.authorId = authorId;
        this.authorName = authorName;
        this.authorAvatar = authorAvatar;
        this.authorInitials = authorInitials;
        this.authorRoleLabel = authorRoleLabel;
        this.authorOwner = authorOwner;
        this.content = content != null ? content : "";
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(DATE_TIME_FORMATTER) : "";
        this.canManage = canManage;
        this.photos = photos != null ? photos : new ArrayList<>();
        this.comments = comments != null ? comments : new ArrayList<>();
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
        this.content = content != null ? content : "";
    }

    public boolean isHasTextContent() {
        return content != null && !content.isBlank();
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

    public List<PhotoViewDto> getPhotos() {
        return photos;
    }

    public void setPhotos(List<PhotoViewDto> photos) {
        this.photos = photos != null ? photos : new ArrayList<>();
    }

    public List<CommentViewDto> getComments() {
        return comments;
    }

    public void setComments(List<CommentViewDto> comments) {
        this.comments = comments != null ? comments : new ArrayList<>();
    }
}

