package com.vietmate.advertising.job;

import com.vietmate.advertising.service.AdCycleService;
import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes ended billing cycles and marks late statements (rule 23 of database/vietmate.sql). Only changes rows that
 * meet the condition, so running it twice changes nothing the second time. R3 has no job code for it yet. Owner: Bắc.
 */
@Component
public class AdCycleJob {

    private static final Logger log = LoggerFactory.getLogger(AdCycleJob.class);

    private final AdCycleService cycles;

    public AdCycleJob(AdCycleService cycles) {
        this.cycles = cycles;
    }

    @Scheduled(cron = "0 20 * * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            int closed = cycles.closeEndedCycles();
            int late = cycles.markOverdue();
            log.info("Advertising cycles: closed {}, overdue {}", closed, late);
        } catch (RuntimeException e) {
            log.error("Advertising cycle job failed; it will run again next hour", e);
        }
    }
}
