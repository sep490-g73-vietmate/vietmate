package com.vietmate.groupplan.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** One choice of a poll (table poll_options); a poll has at least two (DR-33). */
@Entity
@Table(name = "poll_options")
public class PollOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poll_id", nullable = false)
    private Poll poll;

    @Column(name = "option_text", nullable = false, length = 200)
    private String optionText;

    @Column(name = "display_order", nullable = false)
    private short displayOrder = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected PollOption() {
    }

    PollOption(Poll poll, String optionText, int displayOrder) {
        this.poll = poll;
        this.optionText = optionText;
        this.displayOrder = (short) displayOrder;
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
    public Poll getPoll() { return poll; }
    public String getOptionText() { return optionText; }
    public int getDisplayOrder() { return displayOrder; }
}
