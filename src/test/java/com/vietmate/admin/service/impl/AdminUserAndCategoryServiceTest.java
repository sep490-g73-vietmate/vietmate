package com.vietmate.admin.service.impl;

import com.vietmate.admin.dto.CategoryForm;
import com.vietmate.admin.entity.ReportCategory;
import com.vietmate.admin.repository.*;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.admin.service.AdminRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminUserAndCategoryServiceTest {

    @Mock AdminUserQuery userQuery;
    @Mock AdminStatsQuery statsQuery;
    @Mock ViolationReportRepository reportRepository;
    @Mock ReportCategoryRepository categoryRepository;

    private AdminUserServiceImpl users() {
        return new AdminUserServiceImpl(userQuery, statsQuery, reportRepository, mock(AccountLockMailer.class));
    }

    private static UserRow row(Long id, String role, String status) {
        UserRow u = mock(UserRow.class);
        when(u.getId()).thenReturn(id);
        when(u.getRole()).thenReturn(role);
        when(u.getStatus()).thenReturn(status);
        return u;
    }

    @Test
    void lockFollowsGbr06() {
        AdminUserServiceImpl service = users();
        UserRow r1 = row(5L, "TRAVELER", "ACTIVE");
        when(userQuery.findRow(5L)).thenReturn(Optional.of(r1));
        UserRow r2 = row(2L, "ADMIN", "ACTIVE");
        when(userQuery.findRow(2L)).thenReturn(Optional.of(r2));

        service.lock(1L, 5L, "  Lừa đảo nhiều thành viên  ");
        verify(userQuery).lock(5L, "Lừa đảo nhiều thành viên");

        assertThatThrownBy(() -> service.lock(1L, 5L, "x")).isInstanceOf(AdminRuleException.class);   // UC121: reason needed
        assertThatThrownBy(() -> service.lock(1L, 1L, "Tự khóa mình")).isInstanceOf(AdminRuleException.class);
        assertThatThrownBy(() -> service.lock(1L, 2L, "Khóa admin khác")).isInstanceOf(AdminRuleException.class);
        verify(userQuery, never()).lock(eq(2L), anyString());
    }

    @Test
    void unlockOnlyLockedAccounts() {
        AdminUserServiceImpl service = users();
        UserRow r3 = row(5L, "TRAVELER", "ACTIVE");
        when(userQuery.findRow(5L)).thenReturn(Optional.of(r3));
        assertThatThrownBy(() -> service.unlock(1L, 5L)).isInstanceOf(AdminRuleException.class);

        UserRow r4 = row(6L, "TRAVELER", "LOCKED");

        when(userQuery.findRow(6L)).thenReturn(Optional.of(r4));
        service.unlock(1L, 6L);
        verify(userQuery).unlock(6L);
    }

    @Test
    void searchEscapesWildcardsAndIgnoresUnknownFilters() {
        users().search(" an_% ", "ROOT", "LOCKED", -3);

        verify(userQuery).search(eq("%an\\_\\%%"), isNull(), eq("LOCKED"), argThat((Pageable p) -> p.getPageNumber() == 0));
    }

    @Test
    void categoryNamesAreUniqueAndUsedCategoriesAreKept() {
        ReportCategoryServiceImpl service = new ReportCategoryServiceImpl(categoryRepository, reportRepository);
        when(categoryRepository.existsByNameIgnoreCase("Spam")).thenReturn(true);
        assertThatThrownBy(() -> service.create(new CategoryForm("  Spam ", null))).isInstanceOf(AdminRuleException.class);

        ReportCategory used = new ReportCategory("Scam", null);
        used.setId(4L);
        when(categoryRepository.findById(4L)).thenReturn(Optional.of(used));
        when(reportRepository.countByCategory_Id(4L)).thenReturn(3L);
        assertThatThrownBy(() -> service.delete(4L)).isInstanceOf(AdminRuleException.class);
        verify(categoryRepository, never()).delete(any());

        service.setVisible(4L, false);   // DR-39: a used category is hidden, never deleted
        assertThat(used.isVisible()).isFalse();
    }

    @Test
    void unusedCategoriesCanBeDeleted() {
        ReportCategoryServiceImpl service = new ReportCategoryServiceImpl(categoryRepository, reportRepository);
        ReportCategory unused = new ReportCategory("Khác", null);
        when(categoryRepository.findById(9L)).thenReturn(Optional.of(unused));
        when(reportRepository.countByCategory_Id(9L)).thenReturn(0L);

        service.delete(9L);
        verify(categoryRepository).delete(unused);
    }
}
