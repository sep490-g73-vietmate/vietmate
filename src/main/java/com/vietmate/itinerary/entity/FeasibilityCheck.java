package com.vietmate.itinerary.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * One feasibility check run of a trip (table feasibility_checks, UC043, UC044, GBR-01).
 * Score = max(0, 100 - 15 * error_count - 5 * warning_count).
 */
@Entity
@Table(name = "feasibility_checks")
public class FeasibilityCheck {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private FeasibilityTriggerType triggerType = FeasibilityTriggerType.RECHECK;

    @Column(name = "score", nullable = false)
    private Byte score = 100;

    @Column(name = "error_count", nullable = false)
    private Short errorCount = 0;

    @Column(name = "warning_count", nullable = false)
    private Short warningCount = 0;

    @Column(name = "issues", columnDefinition = "TEXT")
    private String issues;

    @Column(name = "fix_suggestions", columnDefinition = "TEXT")
    private String fixSuggestions;

    @Column(name = "checked_with_maps", nullable = false)
    private boolean checkedWithMaps = true;

    @Column(name = "checked_by")
    private Long checkedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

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
    public Long getTripId() { return tripId; }
    public void setTripId(Long tripId) { this.tripId = tripId; }
    public FeasibilityTriggerType getTriggerType() { return triggerType; }
    public void setTriggerType(FeasibilityTriggerType triggerType) { this.triggerType = triggerType; }
    public Byte getScore() { return score; }
    public void setScore(Byte score) { this.score = score; }
    public Short getErrorCount() { return errorCount; }
    public void setErrorCount(Short errorCount) { this.errorCount = errorCount; }
    public Short getWarningCount() { return warningCount; }
    public void setWarningCount(Short warningCount) { this.warningCount = warningCount; }
    public String getIssues() { return issues; }
    public void setIssues(String issues) { this.issues = issues; }
    public String getFixSuggestions() { return fixSuggestions; }
    public void setFixSuggestions(String fixSuggestions) { this.fixSuggestions = fixSuggestions; }
    public boolean isCheckedWithMaps() { return checkedWithMaps; }
    public void setCheckedWithMaps(boolean checkedWithMaps) { this.checkedWithMaps = checkedWithMaps; }
    public Long getCheckedBy() { return checkedBy; }
    public void setCheckedBy(Long checkedBy) { this.checkedBy = checkedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}

