package com.vietmate.scheduler;

import com.vietmate.common.config.SchedulingConfig;
import com.vietmate.notification.service.TripReminderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** JOB-03: every day at 08:00, members of trips starting in 3 days or tomorrow are reminded. */
@Component
public class TripReminderJob {

    private static final Logger log = LoggerFactory.getLogger(TripReminderJob.class);
    private final TripReminderService reminderService;

    public TripReminderJob(TripReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @Scheduled(cron = "0 0 8 * * *", zone = SchedulingConfig.ZONE)
    public void scheduled() {
        run(JobClock.now());
    }

    public int run(LocalDateTime now) {
        try {
            int n = reminderService.remindUpcomingTrips(now);
            log.info("JOB-03 at {}: {} reminder(s) created", now, n);
            return n;
        } catch (RuntimeException e) {
            log.error("JOB-03 at {} failed; it runs again tomorrow", now, e);
            return 0;
        }
    }
}
