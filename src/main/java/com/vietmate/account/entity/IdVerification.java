package com.vietmate.account.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A Traveler's request to verify the identity (table id_verifications, UC017, UC123 – UC125, GBR-17). */
@Entity
@Table(name = "id_verifications")
public class IdVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Private folder; set to NULL once the photo is deleted after the decision (GBR-17). */
    @Column(name = "id_card_image_path", length = 255)
    private String idCardImagePath;

    @Column(name = "id_card_back_image_path", length = 255)
    private String idCardBackImagePath;

    @Column(name = "portrait_image_path", length = 255)
    private String portraitImagePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private VerificationStatus status = VerificationStatus.PENDING;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getIdCardImagePath() { return idCardImagePath; }
    public void setIdCardImagePath(String idCardImagePath) { this.idCardImagePath = idCardImagePath; }
    public String getIdCardBackImagePath() { return idCardBackImagePath; }
    public void setIdCardBackImagePath(String idCardBackImagePath) { this.idCardBackImagePath = idCardBackImagePath; }
    public String getPortraitImagePath() { return portraitImagePath; }
    public void setPortraitImagePath(String portraitImagePath) { this.portraitImagePath = portraitImagePath; }
    public VerificationStatus getStatus() { return status; }
    public void setStatus(VerificationStatus status) { this.status = status; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
