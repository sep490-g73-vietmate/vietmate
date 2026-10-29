package com.vietmate.common.job;

import com.vietmate.discovery.job.DiscoveryJobs;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.place.job.LiveLocationCleanupJob;
import com.vietmate.place.service.LiveLocationService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.mockito.Mockito.*;

/** The jobs call their rule once, keep running when one part fails, and complete before starting (JOB-01). */
class JobsTest {

    @Test
    void tripStatusCompletesBeforeStarting() {
        TripLifecycleQuery query = mock(TripLifecycleQuery.class);
        LocalDate today = LocalDate.of(2026, 11, 1);

        new TripStatusJob(query).run(today);

        var order = inOrder(query);
        order.verify(query).complete(today);
        order.verify(query).start(today);
    }

    @Test
    void tripStatusFailureIsLoggedNotThrown() {
        TripLifecycleQuery query = mock(TripLifecycleQuery.class);
        when(query.complete(any())).thenThrow(new IllegalStateException("db down"));

        new TripStatusJob(query).run(LocalDate.now());   // no exception
    }

    @Test
    void liveLocationCleanupLogsFailuresInsteadOfThrowing() {
        LiveLocationService live = mock(LiveLocationService.class);
        when(live.purgeNotNeeded()).thenThrow(new IllegalStateException("db down"));

        new LiveLocationCleanupJob(live).run();   // no exception

        verify(live).purgeNotNeeded();
    }

    @Test
    void discoveryJobsCallTheirServices() {
        JoinRequestService requests = mock(JoinRequestService.class);
        PublicTripService trips = mock(PublicTripService.class);
        DiscoveryJobs jobs = new DiscoveryJobs(requests, trips);

        jobs.expireJoinRequests();
        jobs.unpublishStartedTrips();

        verify(requests).expireOverdue();
        verify(trips).unpublishStarted();
    }
}
