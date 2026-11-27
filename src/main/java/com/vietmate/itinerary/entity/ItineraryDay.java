package com.vietmate.itinerary.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** One day of an itinerary (table itinerary_days); activities are kept in their sequence. */
@Entity
@Table(name = "itinerary_days")
public class ItineraryDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @Column(name = "day_number", nullable = false)
    private Short dayNumber;

    /** Null until the travel dates of the trip are fixed (UC027, UC046); the day is then shown as "Ngày n". */
    @Column(name = "date")
    private LocalDate date;

    @Column(name = "note", length = 500)
    private String note;

    /** Area of this day when the trip covers two destinations (UC041); null = the trip destination. */
    @Column(name = "destination", length = 150)
    private String destination;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence ASC")
    private List<Activity> activities = new ArrayList<>();

    public ItineraryDay() {
    }

    public ItineraryDay(int dayNumber, LocalDate date) {
        this.dayNumber = (short) dayNumber;
        this.date = date;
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

    public void addActivity(Activity activity) {
        activity.setDay(this);
        activities.add(activity);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Trip getTrip() { return trip; }
    public void setTrip(Trip trip) { this.trip = trip; }
    public Short getDayNumber() { return dayNumber; }
    public void setDayNumber(Short dayNumber) { this.dayNumber = dayNumber; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }

    /** Destination of this day: its own area on a two-destination trip, otherwise {@code tripDestination}. */
    public String destinationOr(String tripDestination) {
        return destination != null && !destination.isBlank() ? destination : tripDestination;
    }
    public List<Activity> getActivities() { return activities; }
}
