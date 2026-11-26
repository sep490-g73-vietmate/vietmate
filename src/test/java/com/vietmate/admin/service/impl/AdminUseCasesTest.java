package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.dto.CategoryForm;
import com.vietmate.admin.dto.ReportForm;
import com.vietmate.admin.entity.*;
import com.vietmate.admin.repository.*;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.repository.ModerationTargets.Target;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.mail.EmailService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * W10 3.13 – two tests per use case (one valid, one wrong person or wrong state): UC025, UC120 – UC122, UC126 – UC132,
 * with GBR-06 (locked accounts get an email), GBR-10 / DR-40 (only the reported message), DR-26 and DR-39.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminUseCasesTest {

    private static final Long ADMIN = 1L, REPORTER = 2L, AUTHOR = 3L;

    @Mock AdminUserQuery userQuery;
    @Mock AdminStatsQuery statsQuery;
    @Mock ViolationReportRepository reportRepository;
    @Mock ReportCategoryRepository categoryRepository;
    @Mock ModerationTargets targets;
    @Mock NotificationService notificationService;
    @Mock EmailService emailService;

    private AdminUserServiceImpl users;
    private ViolationReportServiceImpl reports;
    private ReportCategoryServiceImpl categories;
    private ReportCategory spam;

    @BeforeEach
    void setUp() {
        AccountLockMailer mailer = new AccountLockMailer(emailService);
        users = new AdminUserServiceImpl(userQuery, statsQuery, reportRepository, mailer);
        reports = new ViolationReportServiceImpl(reportRepository, categoryRepository, targets, userQuery, notificationService, mailer);
        categories = new ReportCategoryServiceImpl(categoryRepository, reportRepository);
        spam = new ReportCategory("Spam", null);
        spam.setId(1L);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(spam));
        when(reportRepository.save(any())).thenAnswer(inv -> {
            ViolationReport r = inv.getArgument(0);
            if (r.getId() == null) r.setId(50L);
            return r;
        });
        when(emailService.send(anyString(), anyString(), anyString())).thenReturn(true);
        when(targets.find(ReportTargetType.MESSAGE, 70L)).thenReturn(Optional.of(
                new Target(ReportTargetType.MESSAGE, 70L, "Chuyển cọc vào tài khoản lạ", AUTHOR, "VISIBLE")));
        lenient().when(targets.visibleTo(any(), any(), any())).thenReturn(true);
    }

    private static UserRow row(Long id, String role, String status) {
        UserRow u = mock(UserRow.class);
        when(u.getId()).thenReturn(id);
        when(u.getRole()).thenReturn(role);
        when(u.getStatus()).thenReturn(status);
        when(u.getEmail()).thenReturn("u" + id + "@vm.vn");
        when(u.getFullName()).thenReturn("Người " + id);
        return u;
    }

    private static ReportForm form(ReportTargetType type, long id) {
        ReportForm f = new ReportForm();
        f.setTargetType(type);
        f.setTargetId(id);
        f.setCategoryId(1L);
        return f;
    }

    private ViolationReport pending(long id, ReportTargetType type, long targetId) {
        ViolationReport r = new ViolationReport();
        r.setId(id);
        r.setReporterId(REPORTER);
        r.setCategory(spam);
        r.setTargetType(type);
        r.setTargetId(targetId);
        when(reportRepository.findWithCategory(id)).thenReturn(Optional.of(r));
        return r;
    }

    @Nested
    @DisplayName("UC025 report a violation")
    class Report {

        @Test
        @DisplayName("a message can be reported with a visible category: PENDING (DR-40)")
        void valid() {
            assertThat(reports.submit(REPORTER, form(ReportTargetType.MESSAGE, 70L))).isEqualTo(50L);
        }

        @Test
        @DisplayName("a reported thing that does not exist is not found; a second report while one is open is refused")
        void wrongState() {
            when(targets.find(ReportTargetType.POST, 99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> reports.submit(REPORTER, form(ReportTargetType.POST, 99L))).isInstanceOf(NotFoundException.class);

            when(reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(REPORTER, ReportTargetType.MESSAGE, 70L,
                    ReportStatus.PENDING)).thenReturn(true);
            assertThatThrownBy(() -> reports.submit(REPORTER, form(ReportTargetType.MESSAGE, 70L))).isInstanceOf(AdminRuleException.class);
        }

        @Test
        @DisplayName("BR-07: someone outside the trip cannot open or send a report about its post (no hint that it exists)")
        void outsiderCannotSeeTheContent() {
            when(targets.visibleTo(ReportTargetType.POST, 5L, REPORTER)).thenReturn(false);
            assertThatThrownBy(() -> reports.target(ReportTargetType.POST, 5L, REPORTER)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> reports.submit(REPORTER, form(ReportTargetType.POST, 5L))).isInstanceOf(NotFoundException.class);
            verify(targets, never()).find(ReportTargetType.POST, 5L);
            verify(reportRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("UC120 search accounts")
    class Search {

        @Test
        @DisplayName("search by name or email and status is passed to the query")
        void valid() {
            users.search("an", null, "LOCKED", 0);
            verify(userQuery).search(eq("%an%"), isNull(), eq("LOCKED"), any());
        }

        @Test
        @DisplayName("an unknown status filter is ignored instead of breaking the query")
        void wrongFilter() {
            users.search(null, null, "HACKED", 0);
            verify(userQuery).search(isNull(), isNull(), isNull(), any());
        }
    }

    @Nested
    @DisplayName("UC121 lock and UC122 unlock (GBR-06)")
    class Lock {

        @Test
        @DisplayName("UC121: locking needs a reason, locks the account and emails the person")
        void lock() {
            UserRow u = row(5L, "TRAVELER", "ACTIVE");
            when(userQuery.findRow(5L)).thenReturn(Optional.of(u));

            users.lock(ADMIN, 5L, "Lừa đảo đặt cọc");

            verify(userQuery).lock(5L, "Lừa đảo đặt cọc");
            verify(emailService).send(eq("u5@vm.vn"), contains("bị khóa"), contains("Lừa đảo đặt cọc"));
        }

        @Test
        @DisplayName("UC121: no reason, locking oneself or an Admin is refused and nothing is sent")
        void lockRefused() {
            UserRow u1 = row(2L, "ADMIN", "ACTIVE");
            when(userQuery.findRow(2L)).thenReturn(Optional.of(u1));
            assertThatThrownBy(() -> users.lock(ADMIN, 5L, "  ")).isInstanceOf(AdminRuleException.class).hasMessageContaining("lý do");
            assertThatThrownBy(() -> users.lock(ADMIN, ADMIN, "Tự khóa")).isInstanceOf(AdminRuleException.class);
            assertThatThrownBy(() -> users.lock(ADMIN, 2L, "Khóa admin")).isInstanceOf(AdminRuleException.class);
            verify(userQuery, never()).lock(anyLong(), anyString());
            verifyNoInteractions(emailService);
        }

        @Test
        @DisplayName("UC122: a LOCKED account is unlocked and emailed; an account that is not locked is refused")
        void unlock() {
            UserRow u2 = row(6L, "TRAVELER", "LOCKED");
            when(userQuery.findRow(6L)).thenReturn(Optional.of(u2));
            users.unlock(ADMIN, 6L);
            verify(userQuery).unlock(6L);
            verify(emailService).send(eq("u6@vm.vn"), contains("mở khóa"), anyString());

            UserRow u3 = row(7L, "TRAVELER", "ACTIVE");

            when(userQuery.findRow(7L)).thenReturn(Optional.of(u3));
            assertThatThrownBy(() -> users.unlock(ADMIN, 7L)).isInstanceOf(AdminRuleException.class);
        }

        @Test
        @DisplayName("a failing mail server never undoes the lock")
        void emailFailure() {
            UserRow u4 = row(5L, "TRAVELER", "ACTIVE");
            when(userQuery.findRow(5L)).thenReturn(Optional.of(u4));
            when(emailService.send(anyString(), anyString(), anyString())).thenThrow(new IllegalStateException("SMTP down"));
            users.lock(ADMIN, 5L, "Spam nhiều lần");
            verify(userQuery).lock(5L, "Spam nhiều lần");
        }
    }

    @Nested
    @DisplayName("UC126 view reports")
    class ViewReports {

        @Test
        @DisplayName("filter by status: only PENDING reports are asked for")
        void valid() {
            when(reportRepository.search(eq(ReportStatus.PENDING), isNull(), any())).thenReturn(new PageImpl<>(List.of()));
            Page<AdminViews.Report> page = reports.search(ReportStatus.PENDING, null, 0);
            assertThat(page.getContent()).isEmpty();
            verify(reportRepository).search(eq(ReportStatus.PENDING), isNull(), any());
        }

        @Test
        @DisplayName("GBR-10, DR-40: for a reported message the Admin sees only that message, not the chat")
        void onlyTheMessage() {
            AdminViews.ReportTarget t = reports.target(ReportTargetType.MESSAGE, 70L, REPORTER);
            assertThat(t.label()).isEqualTo("Chuyển cọc vào tài khoản lạ");
            verify(targets).visibleTo(ReportTargetType.MESSAGE, 70L, REPORTER);
            verify(targets).find(ReportTargetType.MESSAGE, 70L);
            verifyNoMoreInteractions(targets);
        }
    }

    @Nested
    @DisplayName("UC127 dismiss and UC128 resolve (DR-26)")
    class Handle {

        @Test
        @DisplayName("UC127: dismissed (DISMISSED), nothing hidden, the reporter is told")
        void dismiss() {
            ViolationReport r = pending(7L, ReportTargetType.MESSAGE, 70L);
            reports.handle(7L, ADMIN, ReportAction.NONE, null);
            assertThat(r.getStatus()).isEqualTo(ReportStatus.DISMISSED);
            assertThat(r.getHandledBy()).isEqualTo(ADMIN);
            verify(targets, never()).hide(any(), any());
        }

        @Test
        @DisplayName("UC127: a closed report is never opened again")
        void dismissClosed() {
            ViolationReport r = pending(7L, ReportTargetType.MESSAGE, 70L);
            r.handle(ReportAction.NONE, ADMIN, null, LocalDateTime.now());
            assertThatThrownBy(() -> reports.handle(7L, ADMIN, ReportAction.HIDE_CONTENT, null)).isInstanceOf(AdminRuleException.class);
            assertThat(r.getStatus()).isEqualTo(ReportStatus.DISMISSED);
        }

        @Test
        @DisplayName("UC128: hiding the message resolves the report (RESOLVED)")
        void resolveHide() {
            ViolationReport r = pending(7L, ReportTargetType.MESSAGE, 70L);
            when(targets.hide(ReportTargetType.MESSAGE, 70L)).thenReturn(1);
            reports.handle(7L, ADMIN, ReportAction.HIDE_CONTENT, "Lừa đảo");
            assertThat(r.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        }

        @Test
        @DisplayName("UC128: locking the author emails them; an action that does not fit the target is refused")
        void resolveLock() {
            pending(7L, ReportTargetType.MESSAGE, 70L);
            UserRow u5 = row(AUTHOR, "TRAVELER", "ACTIVE");
            when(userQuery.findRow(AUTHOR)).thenReturn(Optional.of(u5));
            reports.handle(7L, ADMIN, ReportAction.LOCK_ACCOUNT, null);
            verify(userQuery).lock(eq(AUTHOR), contains("#7"));
            verify(emailService).send(eq("u3@vm.vn"), contains("bị khóa"), anyString());

            ViolationReport other = pending(8L, ReportTargetType.MESSAGE, 70L);
            assertThatThrownBy(() -> reports.handle(8L, ADMIN, ReportAction.UNPUBLISH_TRIP, null)).isInstanceOf(AdminRuleException.class);
            assertThat(other.getStatus()).isEqualTo(ReportStatus.PENDING);
        }
    }

    @Nested
    @DisplayName("UC129 – UC132 report categories (DR-39)")
    class Categories {

        @Test
        @DisplayName("UC129: the list shows each category with how often it was used")
        void view() {
            when(categoryRepository.findAllByOrderByVisibleDescNameAsc()).thenReturn(List.of(spam));
            when(reportRepository.countPerCategory()).thenReturn(List.<Object[]>of(new Object[]{1L, 4L}));
            assertThat(categories.list()).singleElement().satisfies(c -> assertThat(c.usage()).isEqualTo(4L));
        }

        @Test
        @DisplayName("UC129: the report form offers only visible categories")
        void onlyVisibleInForm() {
            when(categoryRepository.findByVisibleTrueOrderByNameAsc()).thenReturn(List.of(spam));
            assertThat(categories.active()).extracting(AdminViews.Category::name).containsExactly("Spam");
        }

        @Test
        @DisplayName("UC130: a new category is saved; an empty or duplicate name is refused")
        void add() {
            when(categoryRepository.save(any())).thenAnswer(inv -> {
                ReportCategory c = inv.getArgument(0);
                c.setId(9L);
                return c;
            });
            assertThat(categories.create(new CategoryForm("Quấy rối", "Lời lẽ xúc phạm"))).isEqualTo(9L);
            assertThatThrownBy(() -> categories.create(new CategoryForm("  ", null))).isInstanceOf(AdminRuleException.class);
            when(categoryRepository.existsByNameIgnoreCase("spam")).thenReturn(true);
            assertThatThrownBy(() -> categories.create(new CategoryForm("spam", null))).isInstanceOf(AdminRuleException.class);
        }

        @Test
        @DisplayName("UC131: renaming works; taking the name of another category is refused")
        void edit() {
            categories.update(1L, new CategoryForm("Spam quảng cáo", null));
            assertThat(spam.getName()).isEqualTo("Spam quảng cáo");

            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Lừa đảo", 1L)).thenReturn(true);
            assertThatThrownBy(() -> categories.update(1L, new CategoryForm("Lừa đảo", null))).isInstanceOf(AdminRuleException.class);
        }

        @Test
        @DisplayName("UC132: hide and show; a used category cannot be deleted, only hidden")
        void hideShow() {
            categories.setVisible(1L, false);
            assertThat(spam.isVisible()).isFalse();
            categories.setVisible(1L, true);
            assertThat(spam.isVisible()).isTrue();

            when(reportRepository.countByCategory_Id(1L)).thenReturn(2L);
            assertThatThrownBy(() -> categories.delete(1L)).isInstanceOf(AdminRuleException.class);
            verify(categoryRepository, never()).delete(any());
        }
    }
}
