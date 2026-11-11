package com.vietmate.scheduler;

import com.vietmate.common.config.SchedulingConfig;

import java.time.LocalDateTime;
import java.time.ZoneId;

/** "Now" for the jobs, always in Vietnam time whatever the server's zone is. */
final class JobClock {

    private JobClock() {
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of(SchedulingConfig.ZONE));
    }
}
