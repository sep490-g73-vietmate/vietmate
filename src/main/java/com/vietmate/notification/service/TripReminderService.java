package com.vietmate.notification.service;

import java.time.LocalDateTime;

/** JOB-03: reminds the members of trips that start soon. Owner: Tỉnh, module keeper: Long. */
public interface TripReminderService {

    /** Days before the start date on which members are reminded (SRS JOB-03). */
    int[] REMIND_DAYS_BEFORE = {3, 1};

    /**
     * Every ACTIVE member of each UPCOMING trip that starts exactly 3 days or 1 day after {@code now}'s date gets an in-app
     * notification and, by their settings (UC015), an email. A member already reminded for that trip and that mark is not
     * reminded again. If the email cannot be sent the notification is still saved. One transaction per batch of trips.
     *
     * @return how many reminders were created
     */
    int remindUpcomingTrips(LocalDateTime now);
}
