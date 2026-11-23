package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.entity.ReportTargetType;
import com.vietmate.admin.repository.AdminStatsQuery;
import com.vietmate.admin.repository.AdminUserQuery;
import com.vietmate.admin.repository.AdminUserQuery.LabelCount;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.repository.ViolationReportRepository;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.AdminUserService;
import com.vietmate.common.exception.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserServiceImpl implements AdminUserService {

    private static final Logger log = LoggerFactory.getLogger(AdminUserServiceImpl.class);
    static final int PAGE_SIZE = 20;
    private static final Set<String> ROLES = Set.of("TRAVELER", "ADMIN");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "DEACTIVATED", "LOCKED");
    private static final Set<Integer> PERIODS = Set.of(7, 30, 90);
    private static final int DEFAULT_PERIOD = 30;

    private final AdminUserQuery userQuery;
    private final AccountLockMailer mailer;
    private final AdminStatsQuery statsQuery;
    private final ViolationReportRepository reportRepository;

    public AdminUserServiceImpl(AdminUserQuery userQuery, AdminStatsQuery statsQuery,
                                ViolationReportRepository reportRepository,
                                AccountLockMailer mailer) {
        this.userQuery = userQuery;
        this.statsQuery = statsQuery;
        this.reportRepository = reportRepository;
        this.mailer = mailer;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminViews.DashboardStats dashboard() {
        Map<String, Long> users = toMap(userQuery.countByStatus());
        Map<String, Long> trips = toMap(statsQuery.tripsByStatus());
        return new AdminViews.DashboardStats(
                users.values().stream().mapToLong(Long::longValue).sum(), users,
                userQuery.countCreatedSince(LocalDateTime.now().minusDays(7)), userQuery.countVerified(),
                trips.values().stream().mapToLong(Long::longValue).sum(), trips, statsQuery.publishedTrips(),
                statsQuery.pendingVerifications(),
                reportRepository.countByStatus(ReportStatus.PENDING),
                statsQuery.pendingJoinRequests(), statsQuery.totalExpenses());
    }

    @Override
    @Transactional(readOnly = true)
    public AdminViews.Growth growth(int days) {
        int n = period(days);
        LocalDateTime now = LocalDateTime.now();
        LocalDate first = now.toLocalDate().minusDays(n - 1L);
        LocalDateTime from = first.atStartOfDay();
        LocalDateTime previous = from.minusDays(n);
        List<AdminViews.DayCount> users = fillDays(first, n, statsQuery.newUsersByDay(from));
        List<AdminViews.DayCount> trips = fillDays(first, n, statsQuery.newTripsByDay(from));
        return new AdminViews.Growth(n,
                users.stream().mapToLong(AdminViews.DayCount::count).sum(), statsQuery.newUsersBetween(previous, from), users,
                trips.stream().mapToLong(AdminViews.DayCount::count).sum(), statsQuery.newTripsBetween(previous, from), trips,
                statsQuery.activeUsersSince(from));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminViews.Analytics analytics(int days) {
        int n = period(days);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = now.toLocalDate().minusDays(n - 1L).atStartOfDay();

        AdminStatsQuery.Funnel f = statsQuery.funnel(from);
        long base = f.getRegistered();
        List<AdminViews.FunnelStep> funnel = List.of(
                step("Đăng ký tài khoản", f.getRegistered(), base),
                step("Xác thực email", f.getEmailVerified(), base),
                step("Tạo lịch trình", f.getCreatedTrip(), base),
                step("Xác minh CCCD", f.getIdVerified(), base),
                step("Công khai chuyến", f.getPublishedTrip(), base),
                step("Có thành viên trong chuyến", f.getHasGroup(), base));

        Map<String, Long> requests = new LinkedHashMap<>();
        statsQuery.joinRequestsByStatus(from).forEach(r -> requests.put(r.getLabel(), r.getTotal()));
        long approved = requests.getOrDefault("APPROVED", 0L);
        long rejected = requests.getOrDefault("REJECTED", 0L);
        long decided = approved + rejected;

        Double minutes = statsQuery.averageHandlingMinutes(from);
        LocalDateTime oldest = statsQuery.oldestPendingReport();
        return new AdminViews.Analytics(n, funnel, statsQuery.topDestinations(from).stream()
                .map(d -> new AdminViews.Destination(d.getLabel(), d.getTotal())).toList(),
                requests.values().stream().mapToLong(Long::longValue).sum(), approved, rejected,
                decided == 0 ? null : Math.round(approved * 100.0 / decided),
                statsQuery.messagesSince(from), statsQuery.expensesSince(from),
                statsQuery.reportsHandledSince(from), minutes == null ? null : Math.round(minutes / 6.0) / 10.0,
                oldest == null ? null : Duration.between(oldest, now).toHours());
    }

    private static AdminViews.FunnelStep step(String label, long count, long base) {
        return new AdminViews.FunnelStep(label, count, base == 0 ? 0 : Math.round(count * 100.0 / base));
    }

    static int period(int days) {
        return PERIODS.contains(days) ? days : DEFAULT_PERIOD;
    }

    /** One row per day of the period, 0 for the days without any row. */
    static List<AdminViews.DayCount> fillDays(LocalDate first, int days, List<AdminStatsQuery.DayCount> rows) {
        Map<String, Long> byDay = new HashMap<>();
        rows.forEach(r -> byDay.put(r.getDay(), r.getTotal()));
        List<AdminViews.DayCount> filled = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            LocalDate day = first.plusDays(i);
            filled.add(new AdminViews.DayCount(day, byDay.getOrDefault(day.toString(), 0L)));
        }
        return filled;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserRow> search(String keyword, String role, String status, int page) {
        String kw = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().replace("%", "\\%").replace("_", "\\_") + "%";
        String r = role != null && ROLES.contains(role) ? role : null;
        String s = status != null && STATUSES.contains(status) ? status : null;
        return userQuery.search(kw, r, s, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminViews.UserDetail detail(Long userId) {
        UserRow user = userQuery.findRow(userId).orElseThrow(() -> new NotFoundException("User " + userId));
        long reports = reportRepository.findByTargetTypeAndTargetIdAndStatus(ReportTargetType.PROFILE, userId, ReportStatus.PENDING).size();
        return new AdminViews.UserDetail(user, userQuery.countOwnedTrips(userId), userQuery.countActiveMemberships(userId),
                reports, userQuery.verificationsOf(userId));
    }

    @Override
    @Transactional
    public void lock(Long adminId, Long userId, String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new AdminRuleException("Vui lòng nhập lý do khóa tài khoản.");   // MSG02: the reason is required
        }
        if (r.length() < 5 || r.length() > 500) {
            throw new AdminRuleException("Lý do khóa phải dài từ 5 đến 500 ký tự.");
        }
        if (userId.equals(adminId)) {
            throw new AdminRuleException("Bạn không thể tự khóa tài khoản của mình.");
        }
        UserRow user = userQuery.findRow(userId).orElseThrow(() -> new NotFoundException("User " + userId));
        if ("ADMIN".equals(user.getRole())) {
            throw new AdminRuleException("Không thể khóa tài khoản quản trị viên.");
        }
        if ("LOCKED".equals(user.getStatus())) {
            throw new AdminRuleException("Tài khoản này đã bị khóa.");
        }
        userQuery.lock(userId, r);
        mailer.locked(user, r);   // GBR-06: from now on the login is refused with MSG20
        log.info("Admin {} locked user {}: {}", adminId, userId, r);
    }

    @Override
    @Transactional
    public void unlock(Long adminId, Long userId) {
        UserRow user = userQuery.findRow(userId).orElseThrow(() -> new NotFoundException("User " + userId));
        if (!"LOCKED".equals(user.getStatus())) {
            throw new AdminRuleException("Tài khoản này không bị khóa.");
        }
        userQuery.unlock(userId);
        mailer.unlocked(user);
        log.info("Admin {} unlocked user {}", adminId, userId);
    }

    private static Map<String, Long> toMap(List<LabelCount> rows) {
        Map<String, Long> map = new LinkedHashMap<>();
        rows.forEach(r -> map.put(r.getLabel(), r.getTotal()));
        return map;
    }
}
