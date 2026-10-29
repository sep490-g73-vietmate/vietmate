package com.vietmate.discovery.job;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.PublicTripService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Jobs of the discovery module. Both only change rows that meet their condition, so running them twice
 * changes nothing the second time. Owner: Tỉnh.
 */
@Component
public class DiscoveryJobs {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryJobs.class);

    private final JoinRequestService joinRequestService;
    private final PublicTripService publicTripService;

    public DiscoveryJobs(JoinRequestService joinRequestService, PublicTripService publicTripService) {
        this.joinRequestService = joinRequestService;
        this.publicTripService = publicTripService;
    }

    /** JOB-02 (GBR-03): every hour, PENDING join requests older than 72 hours become EXPIRED. */
    @Scheduled(cron = "0 5 * * * *", zone = SchedulingConfig.ZONE)
    public void expireJoinRequests() {
        try {
            int n = joinRequestService.expireOverdue();
            log.info("JOB-02 expired {} join request(s)", n);
        } catch (RuntimeException e) {
            log.error("JOB-02 failed; it will run again next hour", e);
        }
    }

    /**
     * JOB-04: every night after JOB-01, trips that started or are no longer UPCOMING leave the public list
     * (nobody can join them any more).
     */
    @Scheduled(cron = "0 15 0 * * *", zone = SchedulingConfig.ZONE)
    public void unpublishStartedTrips() {
        try {
            int n = publicTripService.unpublishStarted();
            log.info("JOB-04 unpublished {} trip(s)", n);
        } catch (RuntimeException e) {
            log.error("JOB-04 failed; it will run again tomorrow", e);
        }
    }
}
