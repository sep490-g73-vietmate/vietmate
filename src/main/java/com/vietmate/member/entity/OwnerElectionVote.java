package com.vietmate.member.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** One member's vote in an owner election (table owner_election_votes, DR-42: one vote per member). */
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

    /** trip_members.id of the member voted for. */
    @Column(name = "candidate_trip_member_id", nullable = false)
    private Long candidateTripMemberId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected OwnerElectionVote() {
    }

    public OwnerElectionVote(Long electionId, Long voterId, Long candidateTripMemberId) {
        this.electionId = electionId;
        this.voterId = voterId;
        this.candidateTripMemberId = candidateTripMemberId;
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

    public Long getId() { return id; }
    public Long getElectionId() { return electionId; }
    public Long getVoterId() { return voterId; }
    public Long getCandidateTripMemberId() { return candidateTripMemberId; }
}
