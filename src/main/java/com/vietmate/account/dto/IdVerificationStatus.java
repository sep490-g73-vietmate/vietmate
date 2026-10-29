package com.vietmate.account.dto;

import com.vietmate.account.entity.VerificationStatus;

import java.time.LocalDateTime;

/**
 * What the Submit ID Verification page (SCR-44, UC017) shows: whether the account is verified and the latest request.
 * latestStatus is null when the user never sent a request.
 */
public record IdVerificationStatus(boolean verified, VerificationStatus latestStatus, LocalDateTime submittedAt,
                                   String rejectReason) {

    /** A new request can be sent when the account is not verified and no request is waiting (MSG38). */
    public boolean canSubmit() {
        return !verified && latestStatus != VerificationStatus.PENDING;
    }
}
