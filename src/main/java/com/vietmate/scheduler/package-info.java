/**
 * Package <b>scheduler</b> – owner: Tỉnh. Scheduled jobs of R4 IV.4 (JOB-02, JOB-03, JOB-04; JOB-07 is member.job.OwnerVoteCloseJob of Bắc; JOB-01 and JOB-05
 * are still in common.job and account.job). Each job calls one service method of the module that owns the data, passing
 * the current time in Asia/Ho_Chi_Minh so the logic can be tested with any time; the service works in batches, one
 * transaction per batch, and returns how many rows it changed for the log.
 */
package com.vietmate.scheduler;
