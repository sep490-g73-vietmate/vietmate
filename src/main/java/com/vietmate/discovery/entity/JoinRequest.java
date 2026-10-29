package com.vietmate.discovery.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/** A request to join a public trip (table join_requests); decided by the Trip Owner. */
@Entity
@Table(name = "join_requests")
public class JoinRequest {

    /** GBR-03: a PENDING request expires 72 hours after it was sent. */
    public static final Duration LIFETIME = Duration.ofHours(72);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private JoinRequestType type = JoinRequestType.REQUEST;

    @Column(name = "suggested_by")
    private Long suggestedBy;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "match_score", precision = 5, scale = 2)
    private BigDecimal matchScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private JoinRequestStatus status = JoinRequestStatus.PENDING;

    @Column(name = "invitation_id")
    private Long invitationId;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public JoinRequest() {
    }

    public JoinRequest(Long tripId, Long userId, String message, BigDecimal matchScore) {
        this.tripId = tripId;
        this.userId = userId;
        this.message = message;
        this.matchScore = matchScore;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    /** True when the request is still PENDING but older than {@link #LIFETIME}; JOB-02 has not marked it yet. */
    public boolean isOverdue(LocalDateTime now) {
        return status == JoinRequestStatus.PENDING && createdAt != null && createdAt.plus(LIFETIME).isBefore(now);
    }

    public LocalDateTime expiresAt() {
        return createdAt == null ? null : createdAt.plus(LIFETIME);
    }

    public void respond(JoinRequestStatus newStatus, LocalDateTime at) {
        this.status = newStatus;
        this.respondedAt = at;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Long getUserId() { return userId; }
    public JoinRequestType getType() { return type; }
    public void setType(JoinRequestType type) { this.type = type; }
    public Long getSuggestedBy() { return suggestedBy; }
    public String getMessage() { return message; }
    public BigDecimal getMatchScore() { return matchScore; }
    public JoinRequestStatus getStatus() { return status; }
    public void setStatus(JoinRequestStatus status) { this.status = status; }
    public LocalDateTime getRespondedAt() { return respondedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
