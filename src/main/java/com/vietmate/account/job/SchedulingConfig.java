package com.vietmate.account.job;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled jobs (JOB-05 here; JOB-01 – JOB-04 and JOB-07 of iteration 2 use it too). Move to common.config when Tỉnh adds the shared config. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
