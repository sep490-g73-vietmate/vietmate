package com.vietmate.groupplan.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** The vote of one member in one poll (table poll_votes); voting again changes the choice (DR-32, uk_poll_votes_poll_user). */
@Entity
@Table(name = "poll_votes")
public class PollVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "poll_id", nullable = false)
    private Long pollId;

    @Column(name = "poll_option_id", nullable = false)
    private Long pollOptionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected PollVote() {
    }

    public PollVote(Long pollId, Long pollOptionId, Long userId) {
        this.pollId = pollId;
        this.pollOptionId = pollOptionId;
        this.userId = userId;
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
    public void setId(Long id) { this.id = id; }
    public Long getPollId() { return pollId; }
    public Long getPollOptionId() { return pollOptionId; }
    public void setPollOptionId(Long pollOptionId) { this.pollOptionId = pollOptionId; }
    public Long getUserId() { return userId; }
}
