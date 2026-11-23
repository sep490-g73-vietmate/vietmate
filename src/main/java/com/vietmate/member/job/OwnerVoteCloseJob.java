package com.vietmate.member.job;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.member.service.OwnerElectionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JOB-07 Close New-Owner Votes (R3 III, BR-11): every hour closes the votes older than 48 hours (or the tie picks older
 * than 24 hours), transfers the Trip Owner role and notifies the group. Only open votes that are due are changed,
 * so a second run changes nothing. Owner: Bắc.
 */
@Component
public class OwnerVoteCloseJob {

    private static final Logger log = LoggerFactory.getLogger(OwnerVoteCloseJob.class);

    private final OwnerElectionService elections;

    public OwnerVoteCloseJob(OwnerElectionService elections) {
        this.elections = elections;
    }

    @Scheduled(cron = "0 25 * * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        try {
            log.info("JOB-07: closed {} new-owner votes", elections.closeDue());
        } catch (RuntimeException e) {
            log.error("JOB-07 failed; it will run again next hour", e);
        }
    }
}
