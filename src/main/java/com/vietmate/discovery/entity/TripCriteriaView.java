package com.vietmate.discovery.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;

/**
 * Read-only view of the companion criteria a Trip Owner set when publishing (table trip_criteria, member module).
 * Only open_slots is changed, by {@code TripCriteriaViewRepository.takeSlot} when a join request is accepted.
 * TODO(Bắc): replace with a member service that returns the criteria and takes a slot.
 */
@Entity
@Immutable
@Table(name = "trip_criteria")
public class TripCriteriaView {

    @Id
    private Long id;

    @Column(name = "trip_id")
    private Long tripId;

    /** TINYINT columns map to Byte (schema validation); the getters return Integer. */
    @Column(name = "min_age")
    private Byte minAge;

    @Column(name = "max_age")
    private Byte maxAge;

    /** ANY, MALE or FEMALE. */
    @Column(name = "gender")
    private String gender;

    @Column(name = "min_budget")
    private BigDecimal minBudget;

    @Column(name = "max_budget")
    private BigDecimal maxBudget;

    @Column(name = "interests")
    private String interests;

    @Column(name = "travel_style")
    private String travelStyle;

    @Column(name = "open_slots")
    private Byte openSlots;

    public TripCriteriaView() {
    }

    public TripCriteriaView(Long tripId, Integer minAge, Integer maxAge, String gender, BigDecimal minBudget,
                            BigDecimal maxBudget, String interests, String travelStyle, Integer openSlots) {
        this.tripId = tripId;
        this.minAge = toByte(minAge);
        this.maxAge = toByte(maxAge);
        this.gender = gender;
        this.minBudget = minBudget;
        this.maxBudget = maxBudget;
        this.interests = interests;
        this.travelStyle = travelStyle;
        this.openSlots = toByte(openSlots);
    }

    public Long getTripId() { return tripId; }
    private static Byte toByte(Integer v) {
        return v == null ? null : v.byteValue();
    }

    private static Integer toInt(Byte v) {
        return v == null ? null : v.intValue();
    }

    public Integer getMinAge() { return toInt(minAge); }
    public Integer getMaxAge() { return toInt(maxAge); }
    public String getGender() { return gender; }
    public BigDecimal getMinBudget() { return minBudget; }
    public BigDecimal getMaxBudget() { return maxBudget; }
    public String getInterests() { return interests; }
    public String getTravelStyle() { return travelStyle; }
    public Integer getOpenSlots() { return toInt(openSlots); }
}
