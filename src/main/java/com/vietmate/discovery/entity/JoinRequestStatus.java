package com.vietmate.discovery.entity;

/** join_requests.status; PENDING requests expire 72 hours after they were sent or when the trip starts (GBR-03, DR-16, JOB-02). */
public enum JoinRequestStatus {
    PENDING, APPROVED, REJECTED, CANCELLED, EXPIRED
}
