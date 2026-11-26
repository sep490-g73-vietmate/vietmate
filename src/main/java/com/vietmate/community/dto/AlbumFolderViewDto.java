package com.vietmate.community.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class AlbumFolderViewDto {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Long id;
    private Long tripId;
    private String name;
    private Long createdBy;
    private String creatorName;
    private boolean isDefault;
    private long photoCount;
    private boolean canEdit;
    private boolean canDelete;
    private LocalDateTime createdAt;
    private String formattedDate;

    public AlbumFolderViewDto() {
    }

    public AlbumFolderViewDto(Long id,
                              Long tripId,
                              String name,
                              Long createdBy,
                              String creatorName,
                              boolean isDefault,
                              long photoCount,
                              boolean canEdit,
                              boolean canDelete,
                              LocalDateTime createdAt) {
        this.id = id;
        this.tripId = tripId;
        this.name = name;
        this.createdBy = createdBy;
        this.creatorName = creatorName;
        this.isDefault = isDefault;
        this.photoCount = photoCount;
        this.canEdit = canEdit;
        this.canDelete = canDelete;
        this.createdAt = createdAt;
        this.formattedDate = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public String getCreatorName() {
        return creatorName;
    }

    public void setCreatorName(String creatorName) {
        this.creatorName = creatorName;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean aDefault) {
        isDefault = aDefault;
    }

    public long getPhotoCount() {
        return photoCount;
    }

    public void setPhotoCount(long photoCount) {
        this.photoCount = photoCount;
    }

    public boolean isCanEdit() {
        return canEdit;
    }

    public void setCanEdit(boolean canEdit) {
        this.canEdit = canEdit;
    }

    public boolean isCanDelete() {
        return canDelete;
    }

    public void setCanDelete(boolean canDelete) {
        this.canDelete = canDelete;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
        this.formattedDate = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
    }

    public String getFormattedDate() {
        return formattedDate;
    }

    public void setFormattedDate(String formattedDate) {
        this.formattedDate = formattedDate;
    }
}
