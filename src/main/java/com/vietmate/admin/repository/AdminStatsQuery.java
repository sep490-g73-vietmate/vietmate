package com.vietmate.admin.repository;

import com.vietmate.admin.entity.ReportCategory;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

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
}
