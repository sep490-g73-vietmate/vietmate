package com.vietmate.scheduler;

import com.vietmate.itinerary.entity.Trip;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.repository.NotificationRepository;
import com.vietmate.notification.repository.TripReminderQuery;
import com.vietmate.notification.service.NotificationService;
import com.vietmate.notification.service.TripReminderService;
import com.vietmate.notification.service.impl.TripReminderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** JOB-03: TripReminderJob and TripReminderService.remindUpcomingTrips(now). */
class TripReminderJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 8, 0);

    private TripReminderQuery query;
    private NotificationRepository notificationRepository;
    private NotificationService notificationService;
    private TripReminderServiceImpl service;

    @BeforeEach
    void setUp() {
        query = mock(TripReminderQuery.class);
        notificationRepository = mock(NotificationRepository.class);
        notificationService = mock(NotificationService.class);
        service = new TripReminderServiceImpl(query, notificationRepository, notificationService, TransactionOperations.withoutTransaction());
        when(notificationService.notify(anyLong(), any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(query.upcomingStartingOn(any())).thenReturn(List.of());
    }

    private static Trip trip(long id, LocalDate start) {
        Trip t = new Trip();
        t.setId(id);
        t.setTitle("Chuyến " + id);
        t.setStartDate(start);
        return t;
    }

    @Test
    @DisplayName("due: members of a trip in 3 days and of a trip tomorrow are reminded, each with its own mark")
    void due() {
        when(query.upcomingStartingOn(LocalDate.of(2026, 11, 15))).thenReturn(List.of(trip(10L, LocalDate.of(2026, 11, 15))));
        when(query.upcomingStartingOn(LocalDate.of(2026, 11, 13))).thenReturn(List.of(trip(11L, LocalDate.of(2026, 11, 13))));
        when(query.activeMemberIds(10L)).thenReturn(List.of(1L, 2L));
        when(query.activeMemberIds(11L)).thenReturn(List.of(3L));

        assertThat(service.remindUpcomingTrips(NOW)).isEqualTo(3);

        verify(notificationService).notify(eq(1L), eq(NotificationType.TRIP_REMINDER), anyString(), contains("sau 3 ngày"),
                eq("/itineraries/10?nhac=3"));
        verify(notificationService).notify(eq(3L), eq(NotificationType.TRIP_REMINDER), anyString(), contains("ngày mai"),
                eq("/itineraries/11?nhac=1"));
    }

    @Test
    @DisplayName("not due / already reminded: no trip on those days, or the member got this reminder before: nothing new")
    void notDueAndNoDuplicates() {
        assertThat(service.remindUpcomingTrips(NOW)).isZero();

        when(query.upcomingStartingOn(LocalDate.of(2026, 11, 13))).thenReturn(List.of(trip(11L, LocalDate.of(2026, 11, 13))));
        when(query.activeMemberIds(11L)).thenReturn(List.of(3L, 4L));
        when(notificationRepository.existsByUserIdAndTypeAndLink(3L, NotificationType.TRIP_REMINDER, "/itineraries/11?nhac=1"))
                .thenReturn(true);

        assertThat(service.remindUpcomingTrips(NOW)).isEqualTo(1);
        verify(notificationService, never()).notify(eq(3L), any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("an email failure does not undo the reminder: notify() keeps the in-app notification and returns true")
    void emailFailureStillCounts() {
        // NotificationServiceImpl stores the notification first and only logs a failed email (NotificationServiceImplTest)
        when(query.upcomingStartingOn(LocalDate.of(2026, 11, 13))).thenReturn(List.of(trip(11L, LocalDate.of(2026, 11, 13))));
        when(query.activeMemberIds(11L)).thenReturn(List.of(3L));
        assertThat(service.remindUpcomingTrips(NOW)).isEqualTo(1);
    }

    @Test
    @DisplayName("a failing batch of trips is skipped; the other batch is still reminded")
    void oneBatchFails() {
        List<Trip> trips = LongStream.rangeClosed(1, 60).mapToObj(id -> trip(id, LocalDate.of(2026, 11, 13))).toList();   // 50 + 10
        when(query.upcomingStartingOn(LocalDate.of(2026, 11, 13))).thenReturn(trips);
        when(query.activeMemberIds(anyLong())).thenReturn(List.of(7L));
        when(query.activeMemberIds(1L)).thenThrow(new IllegalStateException("db timeout"));

        assertThat(service.remindUpcomingTrips(NOW)).isEqualTo(10);
    }

    @Test
    @DisplayName("the job passes its time and logs a failure instead of throwing")
    void job() {
        TripReminderService s = mock(TripReminderService.class);
        when(s.remindUpcomingTrips(NOW)).thenReturn(5);
        assertThat(new TripReminderJob(s).run(NOW)).isEqualTo(5);
        when(s.remindUpcomingTrips(NOW)).thenThrow(new IllegalStateException("db down"));
        assertThat(new TripReminderJob(s).run(NOW)).isZero();
    }
}
