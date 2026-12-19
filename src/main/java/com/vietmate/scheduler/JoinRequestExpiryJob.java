package com.vietmate.scheduler;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.discovery.service.JoinRequestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** JOB-02 (GBR-03, DR-16): every 6 hours, PENDING join requests past 72 hours or of started trips expire. */
@Component
public class JoinRequestExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(JoinRequestExpiryJob.class);
    private final JoinRequestService joinRequestService;

    public JoinRequestExpiryJob(JoinRequestService joinRequestService) {
        this.joinRequestService = joinRequestService;
    }

    @Scheduled(cron = "0 0 */6 * * *", zone = SchedulingConfig.ZONE)
    public void scheduled() {
        run(JobClock.now());
    }

    public int run(LocalDateTime now) {
        try {
            int n = joinRequestService.expireOverdue(now);
            log.info("JOB-02 at {}: {} join request(s) expired", now, n);
            return n;
        } catch (RuntimeException e) {
            log.error("JOB-02 at {} failed; it runs again in 6 hours", now, e);
            return 0;
        }
    }
}
