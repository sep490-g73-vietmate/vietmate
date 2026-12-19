package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.ReportForm;
import com.vietmate.admin.entity.*;
import com.vietmate.admin.repository.AdminUserQuery;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.repository.ModerationTargets;
import com.vietmate.admin.repository.ModerationTargets.Target;
import com.vietmate.admin.repository.ReportCategoryRepository;
import com.vietmate.admin.repository.ViolationReportRepository;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ViolationReportServiceImplTest {

    private static final Long ADMIN = 1L;
    private static final Long REPORTER = 2L;
    private static final Long OWNER = 3L;

    @Mock ViolationReportRepository reportRepository;
    @Mock ReportCategoryRepository categoryRepository;
    @Mock ModerationTargets targets;
    @Mock AdminUserQuery userQuery;
    @Mock NotificationService notificationService;

    private ViolationReportServiceImpl service;
    private ReportCategory spam;

    @BeforeEach
    void setUp() {
        service = new ViolationReportServiceImpl(reportRepository, categoryRepository, targets, userQuery, notificationService, mock(AccountLockMailer.class));
        spam = new ReportCategory("Spam", null);
        spam.setId(1L);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(spam));
        when(targets.visibleTo(any(), any(), any())).thenReturn(true);
        when(targets.find(ReportTargetType.TRIP, 12L))
                .thenReturn(Optional.of(new Target(ReportTargetType.TRIP, 12L, "Đà Lạt", OWNER, "PUBLISHED")));
        when(reportRepository.save(any())).thenAnswer(inv -> {
            ViolationReport r = inv.getArgument(0);
            r.setId(50L);
            return r;
        });
    }

    private static ReportForm form(ReportTargetType type, long id) {
        ReportForm f = new ReportForm();
        f.setTargetType(type);
        f.setTargetId(id);
        f.setCategoryId(1L);
        f.setDescription("  Lừa đảo đặt cọc  ");
        return f;
    }

    private ViolationReport pendingReport(long id) {
        ViolationReport r = new ViolationReport();
        r.setId(id);
        r.setReporterId(REPORTER);
        r.setCategory(spam);
        r.setTargetType(ReportTargetType.TRIP);
        r.setTargetId(12L);
        when(reportRepository.findWithCategory(id)).thenReturn(Optional.of(r));
        return r;
    }

    private static UserRow row(Long id, String role) {
        UserRow u = mock(UserRow.class);
        when(u.getId()).thenReturn(id);
        when(u.getRole()).thenReturn(role);
        return u;
    }

    @Test
    void submitSavesAPendingReport() {
        service.submit(REPORTER, form(ReportTargetType.TRIP, 12L));

        ArgumentCaptor<ViolationReport> saved = ArgumentCaptor.forClass(ViolationReport.class);
        verify(reportRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(saved.getValue().getDescription()).isEqualTo("Lừa đảo đặt cọc");
    }

    @Test
    void usersCannotReportThemselvesOrTwice() {
        assertThatThrownBy(() -> service.submit(OWNER, form(ReportTargetType.TRIP, 12L))).isInstanceOf(AdminRuleException.class);

        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(REPORTER, ReportTargetType.TRIP, 12L, ReportStatus.PENDING))
                .thenReturn(true);
        assertThatThrownBy(() -> service.submit(REPORTER, form(ReportTargetType.TRIP, 12L))).isInstanceOf(AdminRuleException.class);
        verify(reportRepository, never()).save(any());
    }

    @Test
    void inactiveCategoriesCannotBeUsed() {
        spam.setVisible(false);
        assertThatThrownBy(() -> service.submit(REPORTER, form(ReportTargetType.TRIP, 12L))).isInstanceOf(AdminRuleException.class);
    }

    @Test
    void unpublishingClosesEveryPendingReportOfTheTrip() {
        ViolationReport first = pendingReport(7L);
        ViolationReport other = new ViolationReport();
        other.setId(8L);
        other.setCategory(spam);
        when(reportRepository.findByTargetTypeAndTargetIdAndStatus(ReportTargetType.TRIP, 12L, ReportStatus.PENDING))
                .thenReturn(new ArrayList<>(List.of(first, other)));

        service.handle(7L, ADMIN, ReportAction.UNPUBLISH_TRIP, " Đã xác minh quảng cáo ");

        verify(targets).unpublishTrip(12L);
        assertThat(first.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(other.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(other.getAction()).isEqualTo(ReportAction.UNPUBLISH_TRIP);
        assertThat(first.getHandledBy()).isEqualTo(ADMIN);
        assertThat(first.getHandlingNote()).isEqualTo("Đã xác minh quảng cáo");
    }

    @Test
    void actionsMustFitTheTarget() {
        ViolationReport r = pendingReport(7L);
        r.setTargetType(ReportTargetType.PROFILE);
        r.setTargetId(OWNER);
        assertThatThrownBy(() -> service.handle(7L, ADMIN, ReportAction.UNPUBLISH_TRIP, null)).isInstanceOf(AdminRuleException.class);
        verify(targets, never()).unpublishTrip(any());
    }

    @Test
    void hidingATripHidesItsRecommendedTripOnly() {
        ViolationReport r = pendingReport(7L);
        when(targets.hide(ReportTargetType.TRIP, 12L)).thenReturn(0);
        assertThatThrownBy(() -> service.handle(7L, ADMIN, ReportAction.HIDE_CONTENT, null)).isInstanceOf(AdminRuleException.class);
        assertThat(r.getStatus()).isEqualTo(ReportStatus.PENDING);

        when(targets.hide(ReportTargetType.TRIP, 12L)).thenReturn(1);
        service.handle(7L, ADMIN, ReportAction.HIDE_CONTENT, null);
        assertThat(r.getStatus()).isEqualTo(ReportStatus.RESOLVED);
    }

    @Test
    void lockingTargetsTheResponsibleTravelerButNeverAnAdmin() {
        pendingReport(7L);
        UserRow r1 = row(OWNER, "TRAVELER");
        when(userQuery.findRow(OWNER)).thenReturn(Optional.of(r1));
        service.handle(7L, ADMIN, ReportAction.LOCK_ACCOUNT, null);
        verify(userQuery).lock(eq(OWNER), argThat((String reason) -> reason.contains("Spam") && reason.contains("#7")));

        ViolationReport again = pendingReport(9L);
        UserRow r2 = row(OWNER, "ADMIN");
        when(userQuery.findRow(OWNER)).thenReturn(Optional.of(r2));
        assertThatThrownBy(() -> service.handle(9L, ADMIN, ReportAction.LOCK_ACCOUNT, null)).isInstanceOf(AdminRuleException.class);
        assertThat(again.getStatus()).isEqualTo(ReportStatus.PENDING);
    }

    @Test
    void dismissingDoesNotTouchTheTarget() {
        ViolationReport r = pendingReport(7L);
        service.handle(7L, ADMIN, ReportAction.NONE, null);

        assertThat(r.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        verifyNoMoreInteractions(userQuery);
        verify(targets, never()).unpublishTrip(any());
    }

    @Test
    void aHandledReportCannotBeHandledAgain() {
        ViolationReport r = pendingReport(7L);
        r.handle(ReportAction.NONE, ADMIN, null, java.time.LocalDateTime.now());
        assertThatThrownBy(() -> service.handle(7L, ADMIN, ReportAction.UNPUBLISH_TRIP, null)).isInstanceOf(AdminRuleException.class);
    }
}
