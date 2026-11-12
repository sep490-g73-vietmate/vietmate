package com.vietmate.member.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * A member suggestion (UC064, GBR-18): a row of join_requests with type SUGGESTION. The discovery module (Tỉnh) owns
 * the REQUEST rows; the member module only reads and writes SUGGESTION rows, so type and status are plain strings here.
 */
@Entity
@Table(name = "join_requests")
public class MemberSuggestion {

    public static final String TYPE = "SUGGESTION";
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "type", nullable = false, length = 20)
    private String type = TYPE;

    @Column(name = "suggested_by")
    private Long suggestedBy;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "status", nullable = false, length = 20)
    private String status = PENDING;

    @Column(name = "invitation_id")
    private Long invitationId;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public MemberSuggestion() {
    }

    public MemberSuggestion(Long tripId, Long userId, Long suggestedBy, String message) {
        this.tripId = tripId;
        this.userId = userId;
        this.suggestedBy = suggestedBy;
        this.message = message;
    }

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public void respond(String newStatus, LocalDateTime at) {
        this.status = newStatus;
        this.respondedAt = at;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Long getUserId() { return userId; }
    public String getType() { return type; }
    public Long getSuggestedBy() { return suggestedBy; }
    public String getMessage() { return message; }
    public String getStatus() { return status; }
    public Long getInvitationId() { return invitationId; }
    public void setInvitationId(Long invitationId) { this.invitationId = invitationId; }
    public LocalDateTime getRespondedAt() { return respondedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
