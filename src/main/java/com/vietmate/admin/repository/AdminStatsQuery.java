package com.vietmate.admin.repository;

import com.vietmate.admin.entity.ReportCategory;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/** Counts for the admin dashboard (SCR-38), read straight from the tables of the other modules. */
public interface AdminStatsQuery extends Repository<ReportCategory, Long> {

    @Query(value = "SELECT status AS label, COUNT(*) AS total FROM trips GROUP BY status", nativeQuery = true)
    List<AdminUserQuery.LabelCount> tripsByStatus();

    /** ID verification requests waiting for the Admin (reviewed in /admin/id-verifications, UC123). */
    @Query(value = "SELECT COUNT(*) FROM id_verifications WHERE status = 'PENDING'", nativeQuery = true)
    long pendingVerifications();

    @Query(value = "SELECT COUNT(*) FROM trips WHERE is_published = TRUE", nativeQuery = true)
    long publishedTrips();

    @Query(value = "SELECT COUNT(*) FROM join_requests WHERE status = 'PENDING'", nativeQuery = true)
    long pendingJoinRequests();

    @Query(value = "SELECT COALESCE(SUM(amount), 0) FROM expenses", nativeQuery = true)
    long totalExpenses();

    interface DayCount {
        String getDay();
        Long getTotal();
    }

    @Query(value = """
            SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS day, COUNT(*) AS total FROM users
            WHERE role = 'TRAVELER' AND created_at >= :from GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')
            """, nativeQuery = true)
    List<DayCount> newUsersByDay(@Param("from") LocalDateTime from);

    @Query(value = """
            SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS day, COUNT(*) AS total FROM trips
            WHERE created_at >= :from GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')
            """, nativeQuery = true)
    List<DayCount> newTripsByDay(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM users WHERE role = 'TRAVELER' AND created_at >= :from AND created_at < :to", nativeQuery = true)
    long newUsersBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query(value = "SELECT COUNT(*) FROM trips WHERE created_at >= :from AND created_at < :to", nativeQuery = true)
    long newTripsBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** users.last_login_at keeps only the latest sign-in, so earlier periods cannot be compared. */
    @Query(value = "SELECT COUNT(*) FROM users WHERE role = 'TRAVELER' AND last_login_at >= :from", nativeQuery = true)
    long activeUsersSince(@Param("from") LocalDateTime from);

    /** Conversion of the Travelers who registered since a date; each step needs the step before it in practice. */
    interface Funnel {
        Long getRegistered();
        Long getEmailVerified();
        Long getIdVerified();
        Long getCreatedTrip();
        Long getPublishedTrip();
        Long getHasGroup();
    }

    @Query(value = """
            SELECT COUNT(*) AS registered,
                   COALESCE(SUM(u.email_verified = TRUE), 0) AS emailVerified,
                   COALESCE(SUM(u.is_verified = TRUE), 0) AS idVerified,
                   COALESCE(SUM(EXISTS (SELECT 1 FROM trips t WHERE t.owner_id = u.id)), 0) AS createdTrip,
                   COALESCE(SUM(EXISTS (SELECT 1 FROM trips t WHERE t.owner_id = u.id AND t.published_at IS NOT NULL)), 0) AS publishedTrip,
                   COALESCE(SUM(EXISTS (SELECT 1 FROM trips t JOIN trip_members m ON m.trip_id = t.id
                                        WHERE t.owner_id = u.id AND m.user_id <> u.id AND m.status = 'ACTIVE')), 0) AS hasGroup
            FROM users u WHERE u.role = 'TRAVELER' AND u.created_at >= :from
            """, nativeQuery = true)
    Funnel funnel(@Param("from") LocalDateTime from);

    interface LabelTotal {
        String getLabel();
        Long getTotal();
    }

    @Query(value = """
            SELECT destination AS label, COUNT(*) AS total FROM trips
            WHERE created_at >= :from GROUP BY destination ORDER BY total DESC, label LIMIT 5
            """, nativeQuery = true)
    List<LabelTotal> topDestinations(@Param("from") LocalDateTime from);

    @Query(value = "SELECT status AS label, COUNT(*) AS total FROM join_requests WHERE created_at >= :from GROUP BY status", nativeQuery = true)
    List<LabelTotal> joinRequestsByStatus(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM messages WHERE created_at >= :from", nativeQuery = true)
    long messagesSince(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM expenses WHERE created_at >= :from", nativeQuery = true)
    long expensesSince(@Param("from") LocalDateTime from);

    @Query(value = "SELECT COUNT(*) FROM violation_reports WHERE handled_at >= :from", nativeQuery = true)
    long reportsHandledSince(@Param("from") LocalDateTime from);

    @Query(value = "SELECT AVG(TIMESTAMPDIFF(MINUTE, created_at, handled_at)) FROM violation_reports WHERE handled_at >= :from AND handled_at >= created_at", nativeQuery = true)
    Double averageHandlingMinutes(@Param("from") LocalDateTime from);

    @Query(value = "SELECT MIN(created_at) FROM violation_reports WHERE status = 'PENDING'", nativeQuery = true)
    LocalDateTime oldestPendingReport();
}
