package com.vietmate.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the scheduled jobs (JOB-xx). Every job uses the zone {@link #ZONE}.
 * Set vietmate.jobs.enabled=false to switch all jobs off (e.g. on a second server instance).
 */
@Configuration("jobSchedulingConfig")   // account/job/SchedulingConfig (Bắc) has the default bean name; it can be removed now
@EnableScheduling
@ConditionalOnProperty(name = "vietmate.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {

    /** Time zone of all job schedules and date rules. */
    public static final String ZONE = "Asia/Ho_Chi_Minh";
}
