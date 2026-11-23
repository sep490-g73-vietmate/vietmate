package com.vietmate.advertising.service;

/** Background work of the advertising module (JOB-08 – JOB-10, impression clean-up of JOB-05). Each method can run twice safely. */
public interface AdJobService {

    /** JOB-08 at 00:00: the amount spent today of every campaign back to 0. */
    int resetDailyBudgets();

    /** JOB-09 every hour: ACTIVE / PAUSED campaigns past their end date or with the total budget spent become ENDED. */
    int endCampaigns();

    /** JOB-10 at 08:00: MSG110 / MSG111 at most once a day per partner, and campaigns that end within 2 days. */
    int sendAlerts();

    /** JOB-05 at 03:00: impressions older than 90 days are deleted; the daily statistics stay. */
    int cleanUpImpressions();
}
