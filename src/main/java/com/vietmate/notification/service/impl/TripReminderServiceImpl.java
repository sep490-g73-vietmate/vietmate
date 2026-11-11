package com.vietmate.notification.service.impl;

import com.vietmate.common.job.Batches;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.repository.NotificationRepository;
import com.vietmate.notification.repository.TripReminderQuery;
import com.vietmate.notification.service.NotificationService;
import com.vietmate.notification.service.TripReminderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** JOB-03 (see {@link TripReminderService}). */
@Service
public class TripReminderServiceImpl implements TripReminderService {

    private static final Logger log = LoggerFactory.getLogger(TripReminderServiceImpl.class);
    static final int TRIPS_PER_BATCH = 50;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TripReminderQuery query;
    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;
    private final TransactionOperations tx;

    public TripReminderServiceImpl(TripReminderQuery query, NotificationRepository notificationRepository,
                                   NotificationService notificationService, TransactionOperations tx) {
        this.query = query;
        this.notificationRepository = notificationRepository;
        this.notificationService = notificationService;
        this.tx = tx;
    }

    @Override
    public int remindUpcomingTrips(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        int total = 0;
        for (int days : REMIND_DAYS_BEFORE) {
            List<Trip> trips = query.upcomingStartingOn(today.plusDays(days));
            total += Batches.run("JOB-03", trips, TRIPS_PER_BATCH, tx, batch -> remindBatch(batch, days), log).done();
        }
        return total;
    }

    private int remindBatch(List<Trip> trips, int days) {
        int created = 0;
        for (Trip trip : trips) {
            String link = link(trip.getId(), days);
            String when = days == 1 ? "ngày mai" : "sau " + days + " ngày";
            for (Long userId : query.activeMemberIds(trip.getId())) {
                if (notificationRepository.existsByUserIdAndTypeAndLink(userId, NotificationType.TRIP_REMINDER, link)) {
                    continue;   // already reminded for this trip and this mark
                }
                boolean stored = notificationService.notify(userId, NotificationType.TRIP_REMINDER, "Chuyến đi sắp khởi hành",
                        "Chuyến \"" + trip.getTitle() + "\" khởi hành " + when + " (" + trip.getStartDate().format(DATE)
                                + "). Hãy kiểm tra lịch trình và checklist đồ mang theo.", link);
                if (stored) {
                    created++;
                }
            }
        }
        return created;
    }

    /** The link also tells the mark apart, so the 3-day and the 1-day reminder are two different notifications. */
    static String link(Long tripId, int days) {
        return "/itineraries/" + tripId + "?nhac=" + days;
    }
}
