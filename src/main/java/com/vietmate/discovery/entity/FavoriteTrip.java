package com.vietmate.discovery.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** A public trip saved by a user (table favorite_trips); one row per user and trip. */
@Entity
@Table(name = "favorite_trips")
public class FavoriteTrip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public FavoriteTrip() {
    }

    public FavoriteTrip(Long userId, Long tripId) {
        this.userId = userId;
        this.tripId = tripId;
    }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getTripId() { return tripId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
