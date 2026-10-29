package com.vietmate.discovery.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;

/**
 * Read-only view of the travel profile fields the match score needs (table travel_profiles, account module).
 * The account entity does not map date_of_birth and budget yet.
 * TODO(Long): replace with an account service method that returns these fields.
 */
@Entity
@Immutable
@Table(name = "travel_profiles")
public class MatchProfile {

    @Id
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    /** Deprecated column, used only when date_of_birth is empty. */
    @Column(name = "age")
    private Byte age;

    /** MALE, FEMALE or OTHER. */
    @Column(name = "gender")
    private String gender;

    @Column(name = "interests")
    private String interests;

    /** Usual budget per person per trip, VND. */
    @Column(name = "budget")
    private BigDecimal budget;

    @Column(name = "travel_style")
    private String travelStyle;

    public MatchProfile() {
    }

    public MatchProfile(Long userId, LocalDate dateOfBirth, Integer age, String gender, String interests,
                        BigDecimal budget, String travelStyle) {
        this.userId = userId;
        this.dateOfBirth = dateOfBirth;
        this.age = age == null ? null : age.byteValue();
        this.gender = gender;
        this.interests = interests;
        this.budget = budget;
        this.travelStyle = travelStyle;
    }

    /** Age today: from the date of birth when known, otherwise the old age column. */
    public Integer ageOn(LocalDate today) {
        if (dateOfBirth != null && !dateOfBirth.isAfter(today)) {
            return Period.between(dateOfBirth, today).getYears();
        }
        return age == null ? null : age.intValue();
    }

    public Long getUserId() { return userId; }
    public String getGender() { return gender; }
    public String getInterests() { return interests; }
    public BigDecimal getBudget() { return budget; }
    public String getTravelStyle() { return travelStyle; }
}
