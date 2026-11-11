package com.vietmate.groupplan.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** One item of the packing checklist of a trip (table checklist_items, UC091 – UC096). */
@Entity
@Table(name = "checklist_items")
public class ChecklistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    /** ACTIVE member in charge (UC094, DR-34); null = not assigned. */
    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "item_name", nullable = false, length = 200)
    private String itemName;

    @Column(name = "is_completed", nullable = false)
    private boolean completed;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ChecklistItem() {
    }

    public ChecklistItem(Long tripId, Long createdBy, String itemName) {
        this.tripId = tripId;
        this.createdBy = createdBy;
        this.itemName = itemName;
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
    public Long getTripId() { return tripId; }
    public Long getCreatedBy() { return createdBy; }
    public Long getAssignedTo() { return assignedTo; }
    public void setAssignedTo(Long assignedTo) { this.assignedTo = assignedTo; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
