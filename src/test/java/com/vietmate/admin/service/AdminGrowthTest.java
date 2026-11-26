package com.vietmate.admin.service;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.repository.AdminStatsQuery;
import com.vietmate.admin.repository.AdminUserQuery;
import com.vietmate.admin.repository.ViolationReportRepository;
import com.vietmate.admin.service.impl.AdminUserServiceImpl;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The overview filter and the analytics page. */
class AdminGrowthTest {

    private final AdminStatsQuery stats = mock(AdminStatsQuery.class);
    private final AdminUserServiceImpl service = new AdminUserServiceImpl(mock(AdminUserQuery.class), stats, mock(ViolationReportRepository.class), mock(com.vietmate.admin.service.impl.AccountLockMailer.class));

    private static AdminStatsQuery.DayCount day(LocalDate date, long total) {
        AdminStatsQuery.DayCount row = mock(AdminStatsQuery.DayCount.class);
        when(row.getDay()).thenReturn(date.toString());
        when(row.getTotal()).thenReturn(total);
        return row;
    }

    @Test
    void growthHasOneBarPerDayIncludingEmptyDays() {
        LocalDate today = LocalDate.now();
        List<AdminStatsQuery.DayCount> users = List.of(day(today, 3));
        when(stats.newUsersByDay(any())).thenReturn(users);
        when(stats.newTripsByDay(any())).thenReturn(List.of());
        when(stats.newUsersBetween(any(), any())).thenReturn(2L);
        when(stats.activeUsersSince(any())).thenReturn(4L);

        AdminViews.Growth growth = service.growth(7);

        assertThat(growth.users()).hasSize(7);
        assertThat(growth.users().get(6)).isEqualTo(new AdminViews.DayCount(today, 3));
        assertThat(growth.users().get(0).count()).isZero();
        assertThat(growth.newUsers()).isEqualTo(3);
        assertThat(growth.newUsersPrevious()).isEqualTo(2);
        assertThat(growth.newTrips()).isZero();
        assertThat(growth.activeUsers()).isEqualTo(4);
    }

    @Test
    void anUnknownPeriodBecomesThirtyDays() {
        when(stats.newUsersByDay(any())).thenReturn(List.of());
        when(stats.newTripsByDay(any())).thenReturn(List.of());
        assertThat(service.growth(5).days()).isEqualTo(30);
        assertThat(service.growth(90).users()).hasSize(90);
    }

    private void funnel(long registered) {
        AdminStatsQuery.Funnel f = mock(AdminStatsQuery.Funnel.class);
        when(f.getRegistered()).thenReturn(registered);
        when(f.getEmailVerified()).thenReturn(registered / 2);
        when(f.getIdVerified()).thenReturn(0L);
        when(f.getCreatedTrip()).thenReturn(0L);
        when(f.getPublishedTrip()).thenReturn(0L);
        when(f.getHasGroup()).thenReturn(0L);
        when(stats.funnel(any())).thenReturn(f);
    }

    private static AdminStatsQuery.LabelTotal label(String name, long total) {
        AdminStatsQuery.LabelTotal row = mock(AdminStatsQuery.LabelTotal.class);
        when(row.getLabel()).thenReturn(name);
        when(row.getTotal()).thenReturn(total);
        return row;
    }

    @Test
    void analyticsWorksOutPercentagesAndHours() {
        funnel(4);
        List<AdminStatsQuery.LabelTotal> places = List.of(label("Đà Lạt", 3));
        List<AdminStatsQuery.LabelTotal> requests = List.of(label("APPROVED", 3), label("REJECTED", 1), label("PENDING", 2));
        when(stats.topDestinations(any())).thenReturn(places);
        when(stats.joinRequestsByStatus(any())).thenReturn(requests);
        when(stats.averageHandlingMinutes(any())).thenReturn(90.0);
        when(stats.oldestPendingReport()).thenReturn(LocalDateTime.now().minusHours(5));

        AdminViews.Analytics a = service.analytics(30);

        assertThat(a.funnel()).hasSize(6);
        assertThat(a.funnel().get(1).percent()).isEqualTo(50);
        assertThat(a.destinations()).containsExactly(new AdminViews.Destination("Đà Lạt", 3));
        assertThat(a.joinRequests()).isEqualTo(6);
        assertThat(a.approvalRate()).isEqualTo(75);
        assertThat(a.averageHandlingHours()).isCloseTo(1.5, within(0.01));
        assertThat(a.oldestPendingHours()).isEqualTo(5);
    }

    @Test
    void analyticsWithNoDataDoesNotDivideByZero() {
        funnel(0);
        when(stats.topDestinations(any())).thenReturn(List.of());
        when(stats.joinRequestsByStatus(any())).thenReturn(List.of());
        when(stats.averageHandlingMinutes(any())).thenReturn(null);

        AdminViews.Analytics a = service.analytics(7);

        assertThat(a.funnel().get(0).percent()).isZero();
        assertThat(a.approvalRate()).isNull();
        assertThat(a.averageHandlingHours()).isNull();
        assertThat(a.oldestPendingHours()).isNull();
    }
}
