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

import java.time.LocalDateTime;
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

    private final AdminUserQuery userQuery;
    private final AdminStatsQuery statsQuery;
    private final ViolationReportRepository reportRepository;

    public AdminUserServiceImpl(AdminUserQuery userQuery, AdminStatsQuery statsQuery,
                                ViolationReportRepository reportRepository) {
        this.userQuery = userQuery;
        this.statsQuery = statsQuery;
        this.reportRepository = reportRepository;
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
        log.info("Admin {} unlocked user {}", adminId, userId);
    }

    private static Map<String, Long> toMap(List<LabelCount> rows) {
        Map<String, Long> map = new LinkedHashMap<>();
        rows.forEach(r -> map.put(r.getLabel(), r.getTotal()));
        return map;
    }
}
