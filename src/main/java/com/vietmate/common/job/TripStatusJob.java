package com.vietmate.common.job;

import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * JOB-01: moves trips along UPCOMING → ONGOING → COMPLETED by their dates and switches off the live location of
 * completed trips (rule 9), every night just after midnight
 * (Vietnam time) and once when the server starts, so a server that was down does not leave trips behind.
 */
@Component
public class TripStatusJob {

    private static final Logger log = LoggerFactory.getLogger(TripStatusJob.class);

    private final TripLifecycleQuery tripQuery;

    public TripStatusJob(TripLifecycleQuery tripQuery) {
        this.tripQuery = tripQuery;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = SchedulingConfig.ZONE)
    public void nightly() {
        run(LocalDate.now(ZoneId.of(SchedulingConfig.ZONE)));
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = Long.MAX_VALUE)
    public void atStartup() {
        nightly();
    }

    /** Completes first, so a trip of one day that is already over goes straight to COMPLETED. Each update has its own transaction. */
    public void run(LocalDate today) {
        try {
            int completed = tripQuery.complete(today);
            int started = tripQuery.start(today);
            int stopped = tripQuery.stopLiveLocationOfCompletedTrips();
            log.info("JOB-01 on {}: {} trip(s) started, {} trip(s) completed, {} live location(s) switched off",
                    today, started, completed, stopped);
        } catch (RuntimeException e) {
            log.error("JOB-01 failed; it will run again tonight", e);
        }
    }
}
