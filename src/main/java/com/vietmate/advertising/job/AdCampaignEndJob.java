package com.vietmate.advertising.job;

import com.vietmate.advertising.service.AdJobService;
import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** JOB-09 End Ad Campaigns, every hour (UC137, BR-30). Owner: Bắc. */
@Component
public class AdCampaignEndJob {

    private static final Logger log = LoggerFactory.getLogger(AdCampaignEndJob.class);

    private final AdJobService jobs;

    public AdCampaignEndJob(AdJobService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(cron = "0 5 * * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            log.info("Advertising campaigns ended: {}", jobs.endCampaigns());
        } catch (RuntimeException e) {
            log.error("Ending advertising campaigns failed; it runs again next hour", e);
        }
    }
}
