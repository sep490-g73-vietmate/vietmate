package com.vietmate.advertising.job;

import com.vietmate.advertising.service.AdJobService;
import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** JOB-10 Advertising Alerts, daily at 08:00 (MSG110, MSG111). Owner: Bắc. */
@Component
public class AdAlertJob {

    private static final Logger log = LoggerFactory.getLogger(AdAlertJob.class);

    private final AdJobService jobs;

    public AdAlertJob(AdJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(cron = "0 0 8 * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            log.info("Advertising alerts sent: {}", jobs.sendAlerts());
        } catch (RuntimeException e) {
            log.error("Advertising alerts failed", e);
        }
    }
}
