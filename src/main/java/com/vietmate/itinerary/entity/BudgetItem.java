package com.vietmate.itinerary.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Planned amount of one category for a trip (table budget_items, UC102, DR-35: one row per trip and category). */
@Entity
@Table(name = "budget_items")
public class BudgetItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false, updatable = false)
    private Long tripId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 20, updatable = false)
    private BudgetCategory category;

    @Column(name = "planned_amount", nullable = false, precision = 12, scale = 0)
    private BigDecimal plannedAmount = BigDecimal.ZERO;

    protected BudgetItem() {
    }

    public BudgetItem(Long tripId, BudgetCategory category, BigDecimal plannedAmount) {
        this.tripId = tripId;
        this.category = category;
        this.plannedAmount = plannedAmount;
    }

    public Long getId() { return id; }
    public Long getTripId() { return tripId; }
    public BudgetCategory getCategory() { return category; }
    public BigDecimal getPlannedAmount() { return plannedAmount; }
    public void setPlannedAmount(BigDecimal plannedAmount) { this.plannedAmount = plannedAmount; }
}
