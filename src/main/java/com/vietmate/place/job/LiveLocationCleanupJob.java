package com.vietmate.place.job;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.place.service.LiveLocationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Part of JOB-05 data cleanup for the place module, every night at 03:10 (Vietnam time): deletes live positions that
 * are switched off or belong to a trip that is not ONGOING (GBR-12, DR-47). The account part of JOB-05 (expired codes,
 * ID card photos) is ExpiredDataCleanupJob (Bắc). Owner: Tỉnh.
 */
@Component
public class LiveLocationCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(LiveLocationCleanupJob.class);

    private final LiveLocationService liveLocationService;

    public LiveLocationCleanupJob(LiveLocationService liveLocationService) {
        this.liveLocationService = liveLocationService;
    }

    @Scheduled(cron = "0 10 3 * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            log.info("JOB-05 (place) deleted {} old live position(s)", liveLocationService.purgeNotNeeded());
        } catch (RuntimeException e) {
            log.error("JOB-05 (place) failed; it will run again tomorrow", e);
        }
    }
}
