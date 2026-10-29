package com.vietmate.common.job;

import com.vietmate.itinerary.entity.Trip;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Bulk status changes of JOB-01 on the trips table. DRAFT itineraries are never touched: they become trips
 * only when published or joined (rule 4).
 * TODO(Bắc): move into the itinerary module if Bắc prefers to own JOB-01.
 */
public interface TripLifecycleQuery extends Repository<Trip, Long> {

    /** UPCOMING trips whose first day has come (and that are not over yet) become ONGOING. */
    @Modifying
    @Transactional
    @Query("update Trip t set t.status = com.vietmate.itinerary.entity.TripStatus.ONGOING "
            + "where t.status = com.vietmate.itinerary.entity.TripStatus.UPCOMING "
            + "and t.startDate <= :today and t.endDate >= :today")
    int start(@Param("today") LocalDate today);

    /** UPCOMING or ONGOING trips whose last day has passed become COMPLETED. */
    @Modifying
    @Transactional
    @Query("update Trip t set t.status = com.vietmate.itinerary.entity.TripStatus.COMPLETED "
            + "where t.status in (com.vietmate.itinerary.entity.TripStatus.UPCOMING, com.vietmate.itinerary.entity.TripStatus.ONGOING) "
            + "and t.endDate < :today")
    int complete(@Param("today") LocalDate today);

    /** Rule 9 (GBR-12, DR-47): live location is switched off once the trip is COMPLETED. */
    @Modifying
    @Transactional
    @Query(value = "UPDATE location_shares ls JOIN trips t ON t.id = ls.trip_id SET ls.is_active = FALSE "
            + "WHERE ls.is_active = TRUE AND t.status = 'COMPLETED'", nativeQuery = true)
    int stopLiveLocationOfCompletedTrips();
}
