package com.vietmate.ai.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Read-only look-ups that decide which AI coin tasks a Traveler can do (UC162 – UC164, BR-37).
 * They read trips, trip_members, itinerary_days, activities, companion_reviews and recommended_trips,
 * which belong to other modules, but never write to them – the same approach as AdminStatsQuery and
 * AdReportQuery. Everything the ai module writes stays in its own ai_* tables.
 */
@Repository
public class AiCoinRewardQuery {

    /** A companion rating the user gave on a COMPLETED trip (BR-37: +5 coins, at most 15 per trip). */
    public record CompanionRating(long id, long tripId) { }

    /** A COMPLETED trip the user shares as a visible recommended trip (BR-37: +15 coins once). */
    public record SharedTrip(long tripId, String title, int dayCount) { }

    /** An AI itinerary the user owns and has not rated yet (UC162). */
    public record UnratedAiTrip(long tripId, String title, String destination, int dayCount) { }

    /** A place of a COMPLETED trip the user took part in and has not reviewed yet (UC163). */
    public record VisitedPlace(long tripId, String tripTitle, long activityId, String placeKey,
                               String placeName, String address) { }

    private final JdbcTemplate jdbc;

    public AiCoinRewardQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<CompanionRating> companionRatingsOnCompletedTrips(Long userId) {
        return jdbc.query("""
                SELECT cr.id, cr.trip_id FROM companion_reviews cr
                JOIN trips t ON t.id = cr.trip_id
                WHERE cr.reviewer_id = ? AND t.status = 'COMPLETED' ORDER BY cr.id""",
                (rs, i) -> new CompanionRating(rs.getLong("id"), rs.getLong("trip_id")), userId);
    }

    public List<SharedTrip> sharedCompletedTrips(Long userId) {
        return jdbc.query("""
                SELECT rt.trip_id, rt.title, t.day_count FROM recommended_trips rt
                JOIN trips t ON t.id = rt.trip_id
                WHERE rt.shared_by = ? AND rt.status = 'VISIBLE' AND t.status = 'COMPLETED'
                ORDER BY rt.trip_id""",
                (rs, i) -> new SharedTrip(rs.getLong("trip_id"), rs.getString("title"), dayCount(rs.getObject("day_count"))),
                userId);
    }

    public List<UnratedAiTrip> unratedAiTrips(Long userId) {
        return jdbc.query("""
                SELECT DISTINCT t.id, t.title, t.destination, t.day_count FROM trips t
                JOIN feasibility_checks fc ON fc.trip_id = t.id
                WHERE t.owner_id = ? AND fc.trigger_type IN ('AI_GENERATE', 'AI_REGENERATE')
                  AND NOT EXISTS (SELECT 1 FROM ai_itinerary_ratings r WHERE r.trip_id = t.id AND r.user_id = ?)
                ORDER BY t.id DESC LIMIT 8""",
                (rs, i) -> new UnratedAiTrip(rs.getLong("id"), rs.getString("title"), rs.getString("destination"),
                        dayCount(rs.getObject("day_count"))),
                userId, userId);
    }

    public List<VisitedPlace> unreviewedPlacesOfCompletedTrips(Long userId) {
        return jdbc.query("""
                SELECT t.id AS trip_id, t.title AS trip_title, a.id AS act_id,
                       COALESCE(NULLIF(a.place_id, ''), CONCAT('ACT_', a.id)) AS pkey, a.place_name, a.address
                FROM trips t
                JOIN trip_members tm ON tm.trip_id = t.id AND tm.user_id = ? AND tm.status = 'ACTIVE'
                JOIN itinerary_days d ON d.trip_id = t.id
                JOIN activities a ON a.day_id = d.id
                WHERE t.status = 'COMPLETED'
                  AND NOT EXISTS (SELECT 1 FROM ai_place_reviews pr WHERE pr.trip_id = t.id AND pr.user_id = ?
                                  AND pr.google_place_id = COALESCE(NULLIF(a.place_id, ''), CONCAT('ACT_', a.id)))
                ORDER BY t.id DESC, d.day_number ASC, a.sequence ASC LIMIT 12""",
                (rs, i) -> new VisitedPlace(rs.getLong("trip_id"), rs.getString("trip_title"), rs.getLong("act_id"),
                        rs.getString("pkey"), rs.getString("place_name"), rs.getString("address")),
                userId, userId);
    }

    private static int dayCount(Object value) {
        return value instanceof Number n ? n.intValue() : 1;
    }

    /** Verified account (users.is_verified) or an approved ID verification (UC017) – BR-37 bonus. */
    public boolean isAccountVerified(Long userId) {
        Integer verified = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ? AND is_verified = TRUE", Integer.class, userId);
        if (verified != null && verified > 0) {
            return true;
        }
        Integer approved = jdbc.queryForObject(
                "SELECT COUNT(*) FROM id_verifications WHERE user_id = ? AND status = 'APPROVED'",
                Integer.class, userId);
        return approved != null && approved > 0;
    }
}
