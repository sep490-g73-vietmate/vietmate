package com.vietmate.scheduler;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.member.service.OwnerElectionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** JOB-07 (UC066, GBR-11): every hour, owner elections that are due get their new Trip Owner. */
@Component
public class OwnerElectionCloseJob {

    private static final Logger log = LoggerFactory.getLogger(OwnerElectionCloseJob.class);
    private final OwnerElectionService electionService;

    public OwnerElectionCloseJob(OwnerElectionService electionService) {
        this.electionService = electionService;
    }

    @Scheduled(cron = "0 0 * * * *", zone = SchedulingConfig.ZONE)
    public void scheduled() {
        run(JobClock.now());
    }

    public int run(LocalDateTime now) {
        try {
            int n = electionService.closeDue(now);
            log.info("JOB-07 at {}: {} owner election(s) closed", now, n);
            return n;
        } catch (RuntimeException e) {
            log.error("JOB-07 at {} failed; former owners stay, it runs again in an hour", now, e);
            return 0;
        }
    }
}
