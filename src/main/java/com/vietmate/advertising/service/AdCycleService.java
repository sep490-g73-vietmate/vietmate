package com.vietmate.advertising.service;

/** Billing cycles over time (rule 23 of database/vietmate.sql); called by the job, so it has no Admin check. */
public interface AdCycleService {

    /** Closes every OPEN statement whose cycle has ended and opens the next cycle of a banner that goes on. */
    int closeEndedCycles();

    /** UNPAID statements past their due date become OVERDUE: the partner's running banners end and the partner is blocked. */
    int markOverdue();
}
