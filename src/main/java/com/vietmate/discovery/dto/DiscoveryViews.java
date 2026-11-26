package com.vietmate.discovery.dto;

import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.JoinRequestType;
import com.vietmate.itinerary.entity.TripTravelStyle;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** Read models of the discovery pages (FE-05); built inside the transaction because open-in-view is off. */
public final class DiscoveryViews {

    private DiscoveryViews() {
    }

    /**
     * Filters of SCR-20; all optional (UC006).
     *
     * @param minRating lowest average rating of the Trip Owner (GBR-14), 0 – 5
     * @param sort      soon (start date), new (published date), budget (lowest first), match (highest % first, signed in)
     */
    public record Filter(String q, LocalDate from, LocalDate to, TripTravelStyle style, BigDecimal minBudget,
                         BigDecimal maxBudget, Double minRating, String sort) {

        public static Filter none() {
            return new Filter(null, null, null, null, null, null, null, "soon");
        }
    }

    /**
     * One trip in a list (SCR-20, SCR-21, SCR-22).
     *
     * @param openSlots   places left (the owner's open slots, or party size minus members when no criteria are set)
     * @param match       null for a guest or when nothing could be compared
     * @param stillPublic false for a favourite that was unpublished or has started
     */
    public record TripCard(Long id, String title, String destination, LocalDate startDate, LocalDate endDate, int days,
                           BigDecimal budget, BigDecimal budgetMin, BigDecimal budgetMax, int partySize,
                           TripTravelStyle travelStyle, long members, Integer openSlots,
                           Long ownerId, String ownerName, boolean ownerVerified, MatchResult match, boolean favorite,
                           boolean stillPublic) {

        /** Upper budget of one person, the amount the pages show first; null when not set (W11-3.4). */
        public BigDecimal perPerson() {
            if (budgetMax != null) {
                return budgetMax;
            }
            return budget == null ? null
                    : budget.divide(BigDecimal.valueOf(Math.max(1, partySize)), 0, java.math.RoundingMode.HALF_UP);
        }

        /** True when the trip has a real range per person ("1.500.000 – 2.000.000 đ / người"). */
        public boolean perPersonRange() {
            return budgetMin != null && perPerson() != null && budgetMin.compareTo(perPerson()) < 0;
        }

        /** Group budget = upper value per person × party size (UC027). */
        public BigDecimal groupBudget() {
            BigDecimal one = perPerson();
            return one == null ? budget : one.multiply(BigDecimal.valueOf(Math.max(1, partySize)));
        }
    }

    /** Public criteria of a trip, as shown to travelers (SCR-23). */
    public record Criteria(Integer minAge, Integer maxAge, String gender, BigDecimal minBudget, BigDecimal maxBudget,
                           String interests, String travelStyle, Integer openSlots) {
    }

    public record Stop(LocalTime startTime, LocalTime endTime, String placeName, String address) {
    }

    public record Day(int dayNumber, LocalDate date, List<Stop> stops) {
    }

    /**
     * SCR-23 Public Trip Details.
     *
     * @param myRequest    the viewer's latest request for this trip, null when none
     * @param canRequest   the viewer may send a join request now
     * @param cannotReason why not, shown instead of the button
     */
    public record TripDetail(TripCard card, String description, String interests, Criteria criteria, List<Day> days,
                             Double ownerRating, long ownerReviews, String ownerAvatar,
                             JoinRequestView myRequest, boolean canRequest, String cannotReason, boolean member) {
    }

    /**
     * A join request as the sender or the Trip Owner sees it.
     *
     * @param overdue PENDING but older than 72 hours: it can no longer be accepted (GBR-03)
     */
    public record JoinRequestView(Long id, Long tripId, String tripTitle, LocalDate tripStart, Long userId, String userName,
                                  String userAvatar, String message, Integer matchScore, JoinRequestStatus status,
                                  boolean overdue, LocalDateTime createdAt, LocalDateTime expiresAt, LocalDateTime respondedAt,
                                  JoinRequestType type, String suggestedByName, MatchResult match) {

        /** UC108: the % shown to the Trip Owner, computed again with the current criteria; else the one saved at sending. */
        public Integer currentScore() {
            return match != null && match.known() ? match.percent() : matchScore;
        }

        public boolean suggestion() {
            return type == JoinRequestType.SUGGESTION;
        }
    }

    /** SCR-24: requests of one trip, for its Trip Owner. */
    public record TripRequests(Long tripId, String tripTitle, Integer openSlots, List<JoinRequestView> pending,
                               List<JoinRequestView> history) {
    }
}
