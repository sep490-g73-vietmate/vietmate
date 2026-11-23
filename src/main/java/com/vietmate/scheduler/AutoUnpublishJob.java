package com.vietmate.scheduler;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.discovery.service.PublicTripService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** JOB-04 (UC047): every day at 23:59, published trips with a start date on or before today are unpublished. */
@Component
public class AutoUnpublishJob {

    private static final Logger log = LoggerFactory.getLogger(AutoUnpublishJob.class);
    private final PublicTripService publicTripService;

    public AutoUnpublishJob(PublicTripService publicTripService) {
        this.publicTripService = publicTripService;
    }

    @Scheduled(cron = "0 59 23 * * *", zone = SchedulingConfig.ZONE)
    public void scheduled() {
        run(JobClock.now());
    }

    public int run(LocalDateTime now) {
        try {
            int n = publicTripService.unpublishStarted(now.toLocalDate());
            log.info("JOB-04 at {}: {} trip(s) unpublished", now, n);
            return n;
        } catch (RuntimeException e) {
            log.error("JOB-04 at {} failed; it runs again tomorrow", now, e);
            return 0;
        }
    }
}
