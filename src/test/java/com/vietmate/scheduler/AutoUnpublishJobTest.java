package com.vietmate.scheduler;

import com.vietmate.account.repository.UserRepository;
import com.vietmate.discovery.repository.*;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.discovery.service.impl.JoinEligibility;
import com.vietmate.discovery.service.impl.MatchScoreServiceImpl;
import com.vietmate.discovery.service.impl.PublicTripServiceImpl;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** JOB-04 (UC047): AutoUnpublishJob and PublicTripService.unpublishStarted(today). */
class AutoUnpublishJobTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 12);

    private PublicTripQuery tripQuery;
    private PublicTripServiceImpl service;

    @BeforeEach
    void setUp() {
        tripQuery = mock(PublicTripQuery.class);
        service = new PublicTripServiceImpl(tripQuery, mock(TripCriteriaViewRepository.class), mock(MatchProfileRepository.class),
                mock(FavoriteTripRepository.class), mock(JoinRequestRepository.class), mock(TripPermissionService.class),
                mock(UserRepository.class), mock(CompanionReviewRepository.class), new MatchScoreServiceImpl(),
                mock(JoinEligibility.class), TransactionOperations.withoutTransaction());
        when(tripQuery.unpublish(any())).thenAnswer(inv -> ((Collection<?>) inv.getArgument(0)).size());
    }

    @Test
    @DisplayName("due: published trips starting today or earlier are unpublished")
    void due() {
        when(tripQuery.findPublishedStartedIds(TODAY)).thenReturn(List.of(10L, 11L));
        assertThat(service.unpublishStarted(TODAY)).isEqualTo(2);
        verify(tripQuery).unpublish(List.of(10L, 11L));
    }

    @Test
    @DisplayName("not due: trips that start tomorrow are not selected, nothing is updated")
    void notDue() {
        when(tripQuery.findPublishedStartedIds(TODAY)).thenReturn(List.of());
        assertThat(service.unpublishStarted(TODAY)).isZero();
        verify(tripQuery, never()).unpublish(any());
    }

    @Test
    @DisplayName("a locked batch fails alone; the others are unpublished and it is retried on the next run")
    void oneBatchFails() {
        List<Long> ids = LongStream.rangeClosed(1, 230).boxed().toList();
        when(tripQuery.findPublishedStartedIds(TODAY)).thenReturn(ids);
        doThrow(new IllegalStateException("row locked")).when(tripQuery).unpublish(argThat(c -> c != null && c.contains(1L)));

        assertThat(service.unpublishStarted(TODAY)).isEqualTo(30);
    }

    @Test
    @DisplayName("the job uses the date of its time and logs a failure instead of throwing")
    void job() {
        PublicTripService s = mock(PublicTripService.class);
        when(s.unpublishStarted(TODAY)).thenReturn(3);
        assertThat(new AutoUnpublishJob(s).run(LocalDateTime.of(2026, 11, 12, 23, 59))).isEqualTo(3);

        when(s.unpublishStarted(TODAY)).thenThrow(new IllegalStateException("db down"));
        assertThat(new AutoUnpublishJob(s).run(LocalDateTime.of(2026, 11, 12, 23, 59))).isZero();
    }
}
