package com.vietmate.account.dto;

import java.time.LocalDateTime;

public class IdVerificationViewDto {

    private boolean verified;
    private boolean pending;
    private boolean rejected;
    private boolean unsubmitted;
    private boolean canSubmit;

    private LocalDateTime submittedAt;
    private LocalDateTime reviewedAt;
    private String rejectReason;
    private String statusName;

    public IdVerificationViewDto() {
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public boolean isPending() {
        return pending;
    }

    public void setPending(boolean pending) {
        this.pending = pending;
    }

    public boolean isRejected() {
        return rejected;
    }

    public void setRejected(boolean rejected) {
        this.rejected = rejected;
    }

    public boolean isUnsubmitted() {
        return unsubmitted;
    }

    public void setUnsubmitted(boolean unsubmitted) {
        this.unsubmitted = unsubmitted;
    }

    public boolean isCanSubmit() {
        return canSubmit;
    }

    public void setCanSubmit(boolean canSubmit) {
        this.canSubmit = canSubmit;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(LocalDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(LocalDateTime reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
    }

    public String getStatusName() {
        return statusName;
    }

    public void setStatusName(String statusName) {
        this.statusName = statusName;
    }
}

