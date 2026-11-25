package com.vietmate.admin.service;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.dto.ReportForm;
import com.vietmate.admin.entity.ReportAction;
import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.entity.ReportTargetType;
import org.springframework.data.domain.Page;

/**
 * Violation reports: users send them (SCR-37), the Admin handles them (SCR-41).
 * Handling applies the action (hide the content, unpublish the trip or lock the responsible account) and closes
 * every PENDING report about the same target.
 */
public interface ViolationReportService {

    /** UC025: the reported thing as the viewer sees it; @throws com.vietmate.common.exception.NotFoundException when it does not exist or the viewer cannot see it */
    AdminViews.ReportTarget target(ReportTargetType type, Long targetId, Long viewerId);

    /** @throws AdminRuleException when the user reports themselves, uses an inactive category or already reported it */
    Long submit(Long reporterId, ReportForm form);

    Page<AdminViews.Report> search(ReportStatus status, ReportTargetType type, int page);

    AdminViews.Report detail(Long reportId);

    /**
     * UC127 / UC128.
     *
     * @param note optional handling note kept with the report (at most 500 characters)
     * @throws AdminRuleException when the report is no longer PENDING or the action does not fit the target
     */
    void handle(Long reportId, Long adminId, ReportAction action, String note);
}
