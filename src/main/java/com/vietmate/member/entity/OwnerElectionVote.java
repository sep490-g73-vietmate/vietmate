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

/** One member's vote in a new-owner vote (table owner_election_votes, UC066): one vote per member, changeable while open (DR-42). */
@Entity
@Table(name = "owner_election_votes")
public class OwnerElectionVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "election_id", nullable = false)
    private Long electionId;

    @Column(name = "voter_id", nullable = false)
    private Long voterId;

    /** trip_members.id of the chosen member. */
    @Column(name = "candidate_trip_member_id", nullable = false)
    private Long candidateTripMemberId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public OwnerElectionVote() {
    }

    public OwnerElectionVote(Long electionId, Long voterId, Long candidateTripMemberId) {
        this.electionId = electionId;
        this.voterId = voterId;
        this.candidateTripMemberId = candidateTripMemberId;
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

    public Long getId() { return id; }
    public Long getElectionId() { return electionId; }
    public Long getVoterId() { return voterId; }
    public Long getCandidateTripMemberId() { return candidateTripMemberId; }
    public void setCandidateTripMemberId(Long candidateTripMemberId) { this.candidateTripMemberId = candidateTripMemberId; }
}
