package com.vietmate.community.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class PhotoViewDto {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy");

    private Long id;
    private Long tripId;
    private Long postId;
    private Long folderId;
    private String folderName;
    private Long uploadedBy;
    private String uploaderName;
    private String uploaderAvatar;
    private String uploaderInitials;
    private String uploaderRoleLabel;
    private boolean uploaderOwner;
    private String url;
    private String caption;
    private LocalDateTime createdAt;
    private String formattedTime;
    private boolean canDelete;

    public PhotoViewDto() {
    }

    public PhotoViewDto(Long id, Long tripId, Long postId, Long uploadedBy, String url, String caption) {
        this.id = id;
        this.tripId = tripId;
        this.postId = postId;
        this.uploadedBy = uploadedBy;
        this.url = url;
        this.caption = caption;
    }

    public PhotoViewDto(Long id,
                        Long tripId,
                        Long postId,
                        Long uploadedBy,
                        String uploaderName,
                        String uploaderAvatar,
                        String uploaderInitials,
                        String uploaderRoleLabel,
                        boolean uploaderOwner,
                        String url,
                        String caption,
                        LocalDateTime createdAt,
                        boolean canDelete) {
        this.id = id;
        this.tripId = tripId;
        this.postId = postId;
        this.uploadedBy = uploadedBy;
        this.uploaderName = uploaderName;
        this.uploaderAvatar = uploaderAvatar;
        this.uploaderInitials = uploaderInitials;
        this.uploaderRoleLabel = uploaderRoleLabel;
        this.uploaderOwner = uploaderOwner;
        this.url = url;
        this.caption = caption;
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
        this.canDelete = canDelete;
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

    public Long getPostId() {
        return postId;
    }

    public void setPostId(Long postId) {
        this.postId = postId;
    }

    public Long getFolderId() {
        return folderId;
    }

    public void setFolderId(Long folderId) {
        this.folderId = folderId;
    }

    public String getFolderName() {
        return folderName;
    }

    public void setFolderName(String folderName) {
        this.folderName = folderName;
    }

    public Long getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(Long uploadedBy) {
        this.uploadedBy = uploadedBy;
    }

    public String getUploaderName() {
        return uploaderName;
    }

    public void setUploaderName(String uploaderName) {
        this.uploaderName = uploaderName;
    }

    public String getUploaderAvatar() {
        return uploaderAvatar;
    }

    public void setUploaderAvatar(String uploaderAvatar) {
        this.uploaderAvatar = uploaderAvatar;
    }

    public String getUploaderInitials() {
        return uploaderInitials;
    }

    public void setUploaderInitials(String uploaderInitials) {
        this.uploaderInitials = uploaderInitials;
    }

    public String getUploaderRoleLabel() {
        return uploaderRoleLabel;
    }

    public void setUploaderRoleLabel(String uploaderRoleLabel) {
        this.uploaderRoleLabel = uploaderRoleLabel;
    }

    public boolean isUploaderOwner() {
        return uploaderOwner;
    }

    public void setUploaderOwner(boolean uploaderOwner) {
        this.uploaderOwner = uploaderOwner;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getCaption() {
        return caption;
    }

    public void setCaption(String caption) {
        this.caption = caption;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
    }

    public String getFormattedTime() {
        return formattedTime;
    }

    public void setFormattedTime(String formattedTime) {
        this.formattedTime = formattedTime;
    }

    public boolean isCanDelete() {
        return canDelete;
    }

    public void setCanDelete(boolean canDelete) {
        this.canDelete = canDelete;
    }
}
