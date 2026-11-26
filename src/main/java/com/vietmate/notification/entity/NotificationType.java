package com.vietmate.notification.entity;

/**
 * notifications.type. Each type belongs to one switch of the notification settings (UC015);
 * account and system notices (VERIFICATION, REPORT, advertising, SYSTEM) are always delivered in the app.
 */
public enum NotificationType {
    INVITATION, JOIN_REQUEST, REVIEW, OWNER_ELECTION, POLL, MESSAGE, EXPENSE, SETTLEMENT,
    VERIFICATION, REPORT, BANNER, AD_STATEMENT, AD_PAYMENT, SYSTEM,
    /** A checklist item was assigned to the user (UC094). */
    CHECKLIST,
    /** The trip starts in 3 days or tomorrow (JOB-03). */
    TRIP_REMINDER
}
