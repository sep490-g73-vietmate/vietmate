package com.vietmate.groupplan.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** A group poll of a trip (table polls, UC071 – UC076). Its choices are {@link PollOption}; the votes are {@link PollVote}. */
@Entity
@Table(name = "polls")
public class Poll {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "creator_id", nullable = false)
    private Long creatorId;

    @Column(name = "question", nullable = false, length = 300)
    private String question;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PollStatus status = PollStatus.OPEN;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "poll", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC, id ASC")
    private List<PollOption> options = new ArrayList<>();

    protected Poll() {
    }

    public Poll(Long tripId, Long creatorId, String question) {
        this.tripId = tripId;
        this.creatorId = creatorId;
        this.question = question;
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

    /** Replaces the choices, numbered 1, 2, 3 ... in the given order. */
    public void replaceOptions(List<String> texts) {
        options.clear();
        int order = 1;
        for (String text : texts) {
            options.add(new PollOption(this, text, order++));
        }
    }

    /** UC074: no more votes from now on. */
    public void close(LocalDateTime when) {
        status = PollStatus.CLOSED;
        closedAt = when;
    }

    public boolean isOpen() { return status == PollStatus.OPEN; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public Long getCreatorId() { return creatorId; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public PollStatus getStatus() { return status; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public List<PollOption> getOptions() { return options; }
}
