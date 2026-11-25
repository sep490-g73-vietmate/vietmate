package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.dto.ReportForm;
import com.vietmate.admin.entity.*;
import com.vietmate.admin.repository.AdminUserQuery;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.repository.ModerationTargets;
import com.vietmate.admin.repository.ModerationTargets.Target;
import com.vietmate.admin.repository.ReportCategoryRepository;
import com.vietmate.admin.repository.ViolationReportRepository;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.ViolationReportService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ViolationReportServiceImpl implements ViolationReportService {

    private static final Logger log = LoggerFactory.getLogger(ViolationReportServiceImpl.class);
    static final int PAGE_SIZE = 20;

    private final ViolationReportRepository reportRepository;
    private final ReportCategoryRepository categoryRepository;
    private final ModerationTargets targets;
    private final AdminUserQuery userQuery;
    private final NotificationService notificationService;
    private final AccountLockMailer mailer;

    public ViolationReportServiceImpl(ViolationReportRepository reportRepository, ReportCategoryRepository categoryRepository,
                                      ModerationTargets targets, AdminUserQuery userQuery,
                                      NotificationService notificationService,
                                      AccountLockMailer mailer) {
        this.reportRepository = reportRepository;
        this.categoryRepository = categoryRepository;
        this.targets = targets;
        this.userQuery = userQuery;
        this.notificationService = notificationService;
        this.mailer = mailer;
    }

    /** Actions that make sense for each kind of target; NONE dismisses the report. */
    public static List<ReportAction> allowedActions(ReportTargetType type) {
        return switch (type) {
            case TRIP -> List.of(ReportAction.UNPUBLISH_TRIP, ReportAction.HIDE_CONTENT, ReportAction.LOCK_ACCOUNT, ReportAction.NONE);
            case PROFILE -> List.of(ReportAction.LOCK_ACCOUNT, ReportAction.NONE);
            case POST, COMMENT, MESSAGE ->
                    List.of(ReportAction.HIDE_CONTENT, ReportAction.LOCK_ACCOUNT, ReportAction.NONE);
        };
    }

    // ------------------------------------------------------------------ users (SCR-37)

    @Override
    @Transactional(readOnly = true)
    public AdminViews.ReportTarget target(ReportTargetType type, Long targetId, Long viewerId) {
        Target t = visibleTarget(type, targetId, viewerId);
        return new AdminViews.ReportTarget(type, targetId, t.label());
    }

    @Override
    @Transactional
    public Long submit(Long reporterId, ReportForm form) {
        Target t = visibleTarget(form.getTargetType(), form.getTargetId(), reporterId);
        if (reporterId.equals(t.responsibleUserId())) {
            throw new AdminRuleException("Bạn không thể báo cáo chính mình hoặc nội dung của mình.");
        }
        ReportCategory category = categoryRepository.findById(form.getCategoryId())
                .filter(ReportCategory::isVisible)
                .orElseThrow(() -> new AdminRuleException("Loại vi phạm không hợp lệ."));
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, form.getTargetType(), form.getTargetId(), ReportStatus.PENDING)) {
            throw new AdminRuleException("Bạn đã báo cáo nội dung này và báo cáo đang chờ xử lý.");
        }
        String description = form.getDescription() == null ? null : form.getDescription().trim();
        if (description != null && description.length() > 1000) {
            throw new AdminRuleException("Mô tả tối đa 1.000 ký tự.");
        }
        ViolationReport r = new ViolationReport();
        r.setReporterId(reporterId);
        r.setCategory(category);
        r.setTargetType(form.getTargetType());
        r.setTargetId(form.getTargetId());
        r.setDescription(description == null || description.isEmpty() ? null : description);
        return reportRepository.save(r).getId();
    }

    /** The reported thing, or 404 when it does not exist or the user cannot see it (no hint that it exists). */
    private Target visibleTarget(ReportTargetType type, Long targetId, Long viewerId) {
        if (type == null || targetId == null || !targets.visibleTo(type, targetId, viewerId)) {
            throw new NotFoundException(type + " " + targetId);
        }
        return targets.find(type, targetId).orElseThrow(() -> new NotFoundException(type + " " + targetId));
    }

    // ------------------------------------------------------------------ admin (SCR-41)

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Page<AdminViews.Report> search(ReportStatus status, ReportTargetType type, int page) {
        PageRequest p = PageRequest.of(Math.max(page, 0), PAGE_SIZE);
        Page<ViolationReport> rows = reportRepository.search(status, type, p);
        return new PageImpl<>(views(rows.getContent(), false), p, rows.getTotalElements());
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AdminViews.Report detail(Long reportId) {
        return views(List.of(find(reportId)), true).get(0);
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void handle(Long reportId, Long adminId, ReportAction action, String note) {
        String handlingNote = note == null || note.isBlank() ? null : note.trim();
        if (handlingNote != null && handlingNote.length() > 500) {
            throw new AdminRuleException("Ghi chú xử lý tối đa 500 ký tự.");
        }
        ViolationReport report = find(reportId);
        if (report.getStatus() != ReportStatus.PENDING) {
            throw new AdminRuleException("Báo cáo này đã được xử lý.");
        }
        if (action == null || !allowedActions(report.getTargetType()).contains(action)) {
            throw new AdminRuleException("Hành động không phù hợp với loại nội dung bị báo cáo.");
        }
        Optional<Target> target = targets.find(report.getTargetType(), report.getTargetId());
        if (target.isEmpty() && action != ReportAction.NONE) {
            throw new AdminRuleException("Nội dung bị báo cáo không còn tồn tại; chỉ có thể bỏ qua báo cáo.");
        }
        switch (action) {
            case HIDE_CONTENT -> {
                if (targets.hide(report.getTargetType(), report.getTargetId()) == 0) {
                    throw new AdminRuleException("Chuyến đi này không có bài chia sẻ đề xuất nào để ẩn.");
                }
            }
            case UNPUBLISH_TRIP -> targets.unpublishTrip(report.getTargetId());
            case LOCK_ACCOUNT -> lockResponsible(target.get(), adminId,
                    "Vi phạm: " + report.getCategory().getName() + " (báo cáo #" + reportId + ")"
                            + (handlingNote == null ? "" : ". " + handlingNote));
            case NONE -> { }
        }
        LocalDateTime now = LocalDateTime.now();
        // Every pending report about the same target is closed with the same decision.
        List<ViolationReport> same = reportRepository.findByTargetTypeAndTargetIdAndStatus(
                report.getTargetType(), report.getTargetId(), ReportStatus.PENDING);
        Set<ViolationReport> toClose = new LinkedHashSet<>(same);
        toClose.add(report);
        toClose.forEach(r -> r.handle(action, adminId, handlingNote, now));
        reportRepository.saveAll(toClose);
        String result = action == ReportAction.NONE
                ? "Quản trị viên đã xem xét và không phát hiện vi phạm."
                : "Quản trị viên đã xử lý nội dung bạn báo cáo. Cảm ơn bạn đã giúp cộng đồng an toàn hơn.";
        notificationService.notifyAll(toClose.stream().map(ViolationReport::getReporterId).toList(),
                NotificationType.REPORT, "Báo cáo vi phạm đã được xử lý", result, null);
        log.info("Admin {} handled report {} ({} {}) with {}; {} report(s) closed", adminId, reportId,
                report.getTargetType(), report.getTargetId(), action, toClose.size());
    }

    private void lockResponsible(Target target, Long adminId, String reason) {
        Long userId = target.responsibleUserId();
        if (userId.equals(adminId)) {
            throw new AdminRuleException("Bạn không thể tự khóa tài khoản của mình.");
        }
        UserRow user = userQuery.findRow(userId).orElseThrow(() -> new NotFoundException("User " + userId));
        if ("ADMIN".equals(user.getRole())) {
            throw new AdminRuleException("Không thể khóa tài khoản quản trị viên.");
        }
        if ("LOCKED".equals(user.getStatus())) {
            return;   // already locked: the report is closed, no second email
        }
        String r = reason.length() > 500 ? reason.substring(0, 500) : reason;
        userQuery.lock(userId, r);
        mailer.locked(user, r);
    }

    private List<AdminViews.Report> views(List<ViolationReport> reports, boolean withTarget) {
        Map<String, Target> targetInfo = new HashMap<>();
        Set<Long> userIds = new HashSet<>();
        for (ViolationReport r : reports) {
            userIds.add(r.getReporterId());
            if (r.getHandledBy() != null) {
                userIds.add(r.getHandledBy());
            }
            if (withTarget || r.getTargetType() == ReportTargetType.PROFILE || r.getTargetType() == ReportTargetType.TRIP) {
                targets.find(r.getTargetType(), r.getTargetId()).ifPresent(t -> {
                    targetInfo.put(r.getTargetType() + ":" + r.getTargetId(), t);
                    userIds.add(t.responsibleUserId());
                });
            }
        }
        Map<Long, UserRow> users = userIds.isEmpty() ? Map.of()
                : userQuery.findRows(userIds).stream().collect(Collectors.toMap(UserRow::getId, Function.identity()));
        return reports.stream().map(r -> {
            Target t = targetInfo.get(r.getTargetType() + ":" + r.getTargetId());
            int others = withTarget && r.getStatus() == ReportStatus.PENDING
                    ? (int) reportRepository.findByTargetTypeAndTargetIdAndStatus(r.getTargetType(), r.getTargetId(), ReportStatus.PENDING)
                    .stream().filter(o -> !o.getId().equals(r.getId())).count()
                    : 0;
            return new AdminViews.Report(r.getId(), r.getReporterId(), name(users, r.getReporterId()),
                    r.getCategory().getId(), r.getCategory().getName(), r.getTargetType(), r.getTargetId(),
                    t == null ? null : t.label(), t == null ? null : t.state(),
                    t == null ? null : t.responsibleUserId(), t == null ? null : name(users, t.responsibleUserId()),
                    r.getDescription(), r.getStatus(), r.getAction(),
                    r.getHandledBy() == null ? null : name(users, r.getHandledBy()), r.getHandlingNote(), r.getHandledAt(), r.getCreatedAt(),
                    allowedActions(r.getTargetType()), others);
        }).toList();
    }

    private ViolationReport find(Long id) {
        return reportRepository.findWithCategory(id).orElseThrow(() -> new NotFoundException("Report " + id));
    }

    private static String name(Map<Long, UserRow> users, Long id) {
        UserRow u = users.get(id);
        return u == null ? "Người dùng #" + id : u.getFullName();
    }
}
