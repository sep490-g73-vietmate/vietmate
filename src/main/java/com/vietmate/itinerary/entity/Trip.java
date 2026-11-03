package com.vietmate.itinerary.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * An itinerary (status DRAFT, private to its owner) or a trip (published or with other members).
 * Table trips; owner_id is kept equal to the OWNER row of trip_members.
 */
@Entity
@Table(name = "trips")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "destination", nullable = false, length = 150)
    private String destination;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "budget", precision = 12, scale = 0)
    private BigDecimal budget;

    @Column(name = "party_size", nullable = false)
    private Byte partySize = 1;

    @Column(name = "interests", length = 500)
    private String interests;

    @Enumerated(EnumType.STRING)
    @Column(name = "travel_style", length = 20)
    private TripTravelStyle travelStyle;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TripStatus status = TripStatus.DRAFT;

    @Column(name = "is_published", nullable = false)
    private boolean published = false;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "share_token_hash", length = 64, unique = true)
    private String shareTokenHash;

    /** Source of a copied itinerary (UC050). */
    @Column(name = "copied_from_trip_id")
    private Long copiedFromTripId;

    @Column(name = "feasibility_checked_at")
    private LocalDateTime feasibilityCheckedAt;

    @Column(name = "feasibility_warnings", columnDefinition = "TEXT")
    private String feasibilityWarnings;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "trip", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dayNumber ASC")
    private List<ItineraryDay> days = new ArrayList<>();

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

    public void addDay(ItineraryDay day) {
        day.setTrip(this);
        days.add(day);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getBudget() { return budget; }
    public void setBudget(BigDecimal budget) { this.budget = budget; }
    public Byte getPartySize() { return partySize; }
    public void setPartySize(Byte partySize) { this.partySize = partySize; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) { this.interests = interests; }
    public TripTravelStyle getTravelStyle() { return travelStyle; }
    public void setTravelStyle(TripTravelStyle travelStyle) { this.travelStyle = travelStyle; }
    public TripStatus getStatus() { return status; }
    public void setStatus(TripStatus status) { this.status = status; }
    public boolean isPublished() { return published; }
    public void setPublished(boolean published) { this.published = published; }
    public LocalDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(LocalDateTime publishedAt) { this.publishedAt = publishedAt; }
    public String getShareTokenHash() { return shareTokenHash; }
    public void setShareTokenHash(String shareTokenHash) { this.shareTokenHash = shareTokenHash; }
    public Long getCopiedFromTripId() { return copiedFromTripId; }
    public void setCopiedFromTripId(Long copiedFromTripId) { this.copiedFromTripId = copiedFromTripId; }
    public LocalDateTime getFeasibilityCheckedAt() { return feasibilityCheckedAt; }
    public void setFeasibilityCheckedAt(LocalDateTime feasibilityCheckedAt) { this.feasibilityCheckedAt = feasibilityCheckedAt; }
    public String getFeasibilityWarnings() { return feasibilityWarnings; }
    public void setFeasibilityWarnings(String feasibilityWarnings) { this.feasibilityWarnings = feasibilityWarnings; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public List<ItineraryDay> getDays() { return days; }
}
