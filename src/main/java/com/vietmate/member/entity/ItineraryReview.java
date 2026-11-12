package com.vietmate.member.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** One round of the group review of an itinerary (UC103, GBR-22): version n, open for 48 hours. */
@Entity
@Table(name = "itinerary_reviews")
public class ItineraryReview {

    public static final long HOURS_OPEN = 48;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "version", nullable = false)
    private Integer version;

    @Column(name = "submitted_by", nullable = false)
    private Long submittedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReviewStatus status = ReviewStatus.OPEN;

    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ItineraryReview() {
    }

    public ItineraryReview(Long tripId, int version, Long submittedBy, LocalDateTime now) {
        this.tripId = tripId;
        this.version = version;
        this.submittedBy = submittedBy;
        this.createdAt = now;
        this.deadlineAt = now.plusHours(HOURS_OPEN);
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

    public boolean isOpen() { return status == ReviewStatus.OPEN; }

    public void close(ReviewStatus result, LocalDateTime at) {
        this.status = result;
        this.closedAt = at;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Integer getVersion() { return version; }
    public Long getSubmittedBy() { return submittedBy; }
    public ReviewStatus getStatus() { return status; }
    public LocalDateTime getDeadlineAt() { return deadlineAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
