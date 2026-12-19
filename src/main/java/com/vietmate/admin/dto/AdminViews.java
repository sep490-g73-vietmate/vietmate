package com.vietmate.admin.dto;

import com.vietmate.admin.entity.ReportAction;
import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.entity.ReportTargetType;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.repository.AdminUserQuery.VerificationRow;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Read models of the admin pages (FE-08); built inside the transaction because open-in-view is off. */
public final class AdminViews {

    private AdminViews() {
    }

    /** SCR-38. Maps are keyed by the status stored in the database (ACTIVE, LOCKED, UPCOMING …). */
    public record DashboardStats(long totalUsers, Map<String, Long> usersByStatus, long newUsersLast7Days, long verifiedUsers,
                                 long totalTrips, Map<String, Long> tripsByStatus, long publishedTrips,
                                 long pendingVerifications, long pendingReports, long pendingJoinRequests, long totalExpenses) {
    }

    /** SCR-39 user details. */
    public record DayCount(LocalDate date, long count) {
    }

    /** New users and trips of a period, day by day, with the same-length period before it. */
    public record Growth(int days, long newUsers, long newUsersPrevious, List<DayCount> users,
                         long newTrips, long newTripsPrevious, List<DayCount> trips, long activeUsers) {
    }

    public record FunnelStep(String label, long count, long percent) {
    }

    public record Destination(String name, long trips) {
    }

    public record Analytics(int days, List<FunnelStep> funnel, List<Destination> destinations,
                            long joinRequests, long approved, long rejected, Long approvalRate,
                            long messages, long expenses,
                            long reportsHandled, Double averageHandlingHours, Long oldestPendingHours) {
    }

    public record UserDetail(UserRow user, long ownedTrips, long activeTrips, long reportsAgainst,
                             List<VerificationRow> verifications) {
    }

    /**
     * SCR-41 report.
     *
     * @param targetLabel       title / name / text of the reported thing; null when it no longer exists
     * @param allowedActions    actions that make sense for this target type
     * @param otherPending      other PENDING reports about the same target (handled together)
     */
    public record Report(Long id, Long reporterId, String reporterName, Long categoryId, String categoryName,
                         ReportTargetType targetType, Long targetId, String targetLabel, String targetState,
                         Long responsibleUserId, String responsibleName, String description, ReportStatus status,
                         ReportAction action, String handlerName, String handlingNote, LocalDateTime handledAt, LocalDateTime createdAt,
                         List<ReportAction> allowedActions, int otherPending) {
    }

    /** SCR-42 row; {@code usage} = number of reports that used the category (a used one cannot be deleted). */
    public record Category(Long id, String name, String description, boolean visible, long usage) {
    }

    /** What a user is about to report (SCR-37). */
    public record ReportTarget(ReportTargetType type, Long id, String label) {
    }
}
