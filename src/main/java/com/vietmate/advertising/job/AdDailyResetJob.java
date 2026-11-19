package com.vietmate.advertising.job;

import com.vietmate.advertising.service.AdJobService;
import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** JOB-08 Reset Daily Ad Budgets, daily at 00:00 (BR-30); also deletes impressions older than 90 days at 03:10 (JOB-05). Owner: Bắc. */
@Component
public class AdDailyResetJob {

    private static final Logger log = LoggerFactory.getLogger(AdDailyResetJob.class);

    private final AdJobService jobs;

    public AdDailyResetJob(AdJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(cron = "0 0 0 * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            log.info("Advertising day reset: {} campaigns", jobs.resetDailyBudgets());
        } catch (RuntimeException e) {
            log.error("Advertising day reset failed; campaigns that reached the daily budget stay hidden until the next run", e);
        }
    }

    @Scheduled(cron = "0 10 3 * * *", zone = SchedulingConfig.ZONE)
    public void cleanUp() {
        try {
            log.info("Advertising impressions deleted: {}", jobs.cleanUpImpressions());
        } catch (RuntimeException e) {
            log.error("Advertising impression clean-up failed", e);
        }
    }
}
