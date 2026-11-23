package com.vietmate.scheduler;

import com.vietmate.account.repository.UserRepository;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.repository.*;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.impl.JoinEligibility;
import com.vietmate.discovery.service.impl.JoinRequestServiceImpl;
import com.vietmate.discovery.service.impl.MatchScoreServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** JOB-02 (GBR-03, DR-16): JoinRequestExpiryJob and JoinRequestService.expireOverdue(now). */
class JoinRequestExpiryJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 6, 0);

    private JoinRequestRepository requestRepository;
    private PublicTripQuery tripQuery;
    private NotificationService notificationService;
    private JoinRequestServiceImpl service;
    private final Map<Long, JoinRequest> rows = new HashMap<>();

    @BeforeEach
    void setUp() {
        requestRepository = mock(JoinRequestRepository.class);
        tripQuery = mock(PublicTripQuery.class);
        notificationService = mock(NotificationService.class);
        service = new JoinRequestServiceImpl(requestRepository, tripQuery, mock(TripCriteriaViewRepository.class),
                mock(MatchProfileRepository.class), mock(TripPermissionService.class), mock(UserRepository.class),
                new MatchScoreServiceImpl(), mock(JoinEligibility.class), mock(InvitationService.class), notificationService,
                TransactionOperations.withoutTransaction(), Optional.empty());
        Trip trip = new Trip();
        trip.setId(10L);
        trip.setTitle("Hà Giang");
        when(tripQuery.findAllById(any())).thenReturn(List.of(trip));
        when(requestRepository.findAllById(any())).thenAnswer(inv -> {
            List<JoinRequest> out = new ArrayList<>();
            ((Iterable<Long>) inv.getArgument(0)).forEach(id -> out.add(rows.get(id)));
            return out;
        });
    }

    private JoinRequest request(long id, Long userId) {
        JoinRequest r = new JoinRequest(10L, userId, null, BigDecimal.ONE);
        r.setId(id);
        r.setCreatedAt(NOW.minusHours(80));
        rows.put(id, r);
        return r;
    }

    @Test
    @DisplayName("due: requests past 72 hours (or of started trips) become EXPIRED and each sender is told")
    void due() {
        JoinRequest a = request(1L, 21L);
        JoinRequest b = request(2L, 22L);
        when(requestRepository.findDueIds(NOW.minusHours(72), LocalDate.of(2026, 11, 12))).thenReturn(List.of(1L, 2L));

        assertThat(service.expireOverdue(NOW)).isEqualTo(2);

        assertThat(a.getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
        assertThat(b.getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
        verify(notificationService).notify(eq(21L), eq(NotificationType.JOIN_REQUEST), anyString(), contains("Hà Giang"), anyString());
        verify(notificationService).notify(eq(22L), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("not due: nothing found, or a request cancelled since the ids were read, is left alone")
    void notDue() {
        when(requestRepository.findDueIds(any(), any())).thenReturn(List.of());
        assertThat(service.expireOverdue(NOW)).isZero();

        JoinRequest cancelled = request(3L, 23L);
        cancelled.respond(JoinRequestStatus.CANCELLED, NOW);
        when(requestRepository.findDueIds(any(), any())).thenReturn(List.of(3L));
        assertThat(service.expireOverdue(NOW)).isZero();
        assertThat(cancelled.getStatus()).isEqualTo(JoinRequestStatus.CANCELLED);
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("a failing batch is rolled back and skipped; the other batches are still done")
    void oneBatchFails() {
        List<Long> ids = LongStream.rangeClosed(1, 250).boxed().toList();   // batches of 200 and 50
        ids.forEach(id -> request(id, 100L + id));
        when(requestRepository.findDueIds(any(), any())).thenReturn(ids);
        doThrow(new IllegalStateException("lock timeout"))
                .when(requestRepository).findAllById(argThat(it -> it != null && it.iterator().next() == 1L));

        assertThat(service.expireOverdue(NOW)).isEqualTo(50);
        assertThat(rows.get(1L).getStatus()).isEqualTo(JoinRequestStatus.PENDING);
        assertThat(rows.get(250L).getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
    }

    @Test
    @DisplayName("the job passes its time to the service and logs a failure instead of throwing")
    void job() {
        JoinRequestService s = mock(JoinRequestService.class);
        when(s.expireOverdue(NOW)).thenReturn(4);
        assertThat(new JoinRequestExpiryJob(s).run(NOW)).isEqualTo(4);

        when(s.expireOverdue(NOW)).thenThrow(new IllegalStateException("db down"));
        assertThat(new JoinRequestExpiryJob(s).run(NOW)).isZero();
    }
}
