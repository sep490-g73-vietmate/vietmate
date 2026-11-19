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

/**
 * The new-owner vote opened when the Trip Owner wants to leave (table owner_elections, UC065, UC066, BR-11):
 * OPEN for 48 hours (DR-41), then COMPLETED by JOB-07; CANCELLED when the owner decides to stay.
 */
@Entity
@Table(name = "owner_elections")
public class OwnerElection {

    public enum Status { OPEN, COMPLETED, CANCELLED }

    /** How the new owner was chosen (BR-11, DR-43). */
    public enum Method { VOTE, TIE_PICK, EARLIEST_MEMBER }

    public static final int VOTE_HOURS = 48;
    public static final int TIE_PICK_HOURS = 24;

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
    private Status status = Status.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", length = 20)
    private Method method;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "deadline_at", nullable = false)
    private LocalDateTime deadlineAt;

    @Column(name = "tie_deadline_at")
    private LocalDateTime tieDeadlineAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public OwnerElection() {
    }

    public OwnerElection(Long tripId, Long oldOwnerId, LocalDateTime now) {
        this.tripId = tripId;
        this.oldOwnerId = oldOwnerId;
        this.startedAt = now;
        this.deadlineAt = now.plusHours(VOTE_HOURS);
    }

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    /** The vote time is over and the former owner is choosing among the tied members. */
    public boolean isWaitingForTiePick() {
        return status == Status.OPEN && tieDeadlineAt != null;
    }

    public void complete(Long newOwner, Method how, LocalDateTime now) {
        status = Status.COMPLETED;
        newOwnerId = newOwner;
        method = how;
        resolvedAt = now;
    }

    public void cancel(LocalDateTime now) {
        status = Status.CANCELLED;
        resolvedAt = now;
    }

    public Long getId() { return id; }
    public Long getTripId() { return tripId; }
    public Long getOldOwnerId() { return oldOwnerId; }
    public Long getNewOwnerId() { return newOwnerId; }
    public Status getStatus() { return status; }
    public Method getMethod() { return method; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public LocalDateTime getDeadlineAt() { return deadlineAt; }
    public LocalDateTime getTieDeadlineAt() { return tieDeadlineAt; }
    public void setTieDeadlineAt(LocalDateTime tieDeadlineAt) { this.tieDeadlineAt = tieDeadlineAt; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }
}
