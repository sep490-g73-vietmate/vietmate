package com.vietmate.place.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A place that can be put in an itinerary (table places, SRS 3.2 PLACE). */
@Entity
@Table(name = "places")
public class Place {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Business identity; PLACE_DB rows use 'VNT-<SECTION>-<item id>' until matched to a Google place. */
    @Column(name = "google_place_id", nullable = false, unique = true)
    private String googlePlaceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private PlaceSource source = PlaceSource.GOOGLE;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "province", length = 100)
    private String province;

    /** e.g. ATTRACTION, RESTAURANT, CAFE, HOTEL, MUSEUM. */
    @Column(name = "place_type", length = 50)
    private String placeType;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "description", length = 1000)
    private String description;

    /** Usual ticket price per person, VND. */
    @Column(name = "ticket_price", precision = 12, scale = 0)
    private BigDecimal ticketPrice;

    @Column(name = "rating", precision = 2, scale = 1)
    private BigDecimal rating;

    /** JSON: periods per weekday from the Places API. */
    @Column(name = "opening_hours", columnDefinition = "TEXT")
    private String openingHours;

    /** Places API value, e.g. OPERATIONAL, CLOSED_TEMPORARILY, CLOSED_PERMANENTLY (GBR-01). */
    @Column(name = "business_status", length = 30)
    private String businessStatus;

    /** Point id in Qdrant; null for places not in the place database. */
    @Column(name = "vector_id", length = 64)
    private String vectorId;

    @Column(name = "hours_refreshed_at")
    private LocalDateTime hoursRefreshedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Place() {
    }

    public Place(String googlePlaceId, PlaceSource source, String name) {
        this.googlePlaceId = googlePlaceId;
        this.source = source;
        this.name = name;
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

    /** Stores opening hours fetched from Google Maps when an itinerary is checked. */
    public void refreshHours(String openingHours, String businessStatus) {
        this.openingHours = openingHours;
        this.businessStatus = businessStatus;
        this.hoursRefreshedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getGooglePlaceId() { return googlePlaceId; }
    public void setGooglePlaceId(String googlePlaceId) { this.googlePlaceId = googlePlaceId; }
    public PlaceSource getSource() { return source; }
    public void setSource(PlaceSource source) { this.source = source; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getPlaceType() { return placeType; }
    public void setPlaceType(String placeType) { this.placeType = placeType; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getTicketPrice() { return ticketPrice; }
    public void setTicketPrice(BigDecimal ticketPrice) { this.ticketPrice = ticketPrice; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public String getOpeningHours() { return openingHours; }
    public String getBusinessStatus() { return businessStatus; }
    public String getVectorId() { return vectorId; }
    public void setVectorId(String vectorId) { this.vectorId = vectorId; }
    public LocalDateTime getHoursRefreshedAt() { return hoursRefreshedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
