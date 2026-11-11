package com.vietmate.member.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** A vote for a new Trip Owner when the owner wants to leave (table owner_elections, UC066, GBR-11, JOB-07). */
@Entity
@Table(name = "owner_elections")
public class OwnerElection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "old_owner_id", nullable = false)
    private Long oldOwnerId;

    @Column(name = "new_owner_id")
    private Long newOwnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OwnerElectionStatus status = OwnerElectionStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", length = 20)
    private OwnerElectionMethod method;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** started_at + 48 hours (DR-41). */
    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    /** Set on a tie: the former owner picks one of the tied members before this time (GBR-11). */
    @Column(name = "tie_deadline_at")
    private LocalDateTime tieDeadlineAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected OwnerElection() {
    }

    public OwnerElection(Long tripId, Long oldOwnerId, LocalDateTime startedAt) {
        this.tripId = tripId;
        this.oldOwnerId = oldOwnerId;
        this.startedAt = startedAt;
        this.deadlineAt = startedAt.plusHours(48);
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

    public void complete(Long newOwner, OwnerElectionMethod how, LocalDateTime at) {
        status = OwnerElectionStatus.COMPLETED;
        newOwnerId = newOwner;
        method = how;
        resolvedAt = at;
    }

    public void cancel(LocalDateTime at) {
        status = OwnerElectionStatus.CANCELLED;
        resolvedAt = at;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Long getOldOwnerId() { return oldOwnerId; }
    public Long getNewOwnerId() { return newOwnerId; }
    public OwnerElectionStatus getStatus() { return status; }
    public OwnerElectionMethod getMethod() { return method; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public LocalDateTime getDeadlineAt() { return deadlineAt; }
    public LocalDateTime getTieDeadlineAt() { return tieDeadlineAt; }
    public void setTieDeadlineAt(LocalDateTime tieDeadlineAt) { this.tieDeadlineAt = tieDeadlineAt; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }
}
