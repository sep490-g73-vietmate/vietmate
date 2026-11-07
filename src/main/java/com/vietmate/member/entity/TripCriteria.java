package com.vietmate.member.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** Companion criteria and open places set when publishing (table trip_criteria, UC046, GBR-21). */
@Entity
@Table(name = "trip_criteria")
public class TripCriteria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    /** TINYINT columns map to Byte (schema validation). */
    @Column(name = "min_age")
    private Byte minAge;

    @Column(name = "max_age")
    private Byte maxAge;

    @Column(name = "gender", nullable = false, length = 20)
    private String gender = "ANY";

    @Column(name = "min_budget")
    private BigDecimal minBudget;

    @Column(name = "max_budget")
    private BigDecimal maxBudget;

    @Column(name = "interests", length = 500)
    private String interests;

    @Column(name = "travel_style", length = 20)
    private String travelStyle;

    @Column(name = "open_slots", nullable = false)
    private Byte openSlots = 1;

    public TripCriteria() {
    }

    public TripCriteria(Long tripId) {
        this.tripId = tripId;
    }

    public Long getId() { return id; }
    public Long getTripId() { return tripId; }
    public Byte getMinAge() { return minAge; }
    public void setMinAge(Byte minAge) { this.minAge = minAge; }
    public Byte getMaxAge() { return maxAge; }
    public void setMaxAge(Byte maxAge) { this.maxAge = maxAge; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public BigDecimal getMinBudget() { return minBudget; }
    public void setMinBudget(BigDecimal minBudget) { this.minBudget = minBudget; }
    public BigDecimal getMaxBudget() { return maxBudget; }
    public void setMaxBudget(BigDecimal maxBudget) { this.maxBudget = maxBudget; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) { this.interests = interests; }
    public String getTravelStyle() { return travelStyle; }
    public void setTravelStyle(String travelStyle) { this.travelStyle = travelStyle; }
    public Byte getOpenSlots() { return openSlots; }
    public void setOpenSlots(Byte openSlots) { this.openSlots = openSlots; }
}
