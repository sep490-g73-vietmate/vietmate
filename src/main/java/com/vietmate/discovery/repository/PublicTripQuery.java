package com.vietmate.discovery.repository;

import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Public trips for the discovery pages; reads the Trip entity of the itinerary module.
 * A trip is public when it is published, UPCOMING, has not started (start date after {@code today}) and still has open
 * places (UC006, DR-12), checked here as well so that it does not depend on JOB-04 having run.
 * TODO(Bắc): move to an itinerary service method for public trips when one exists.
 */
public interface PublicTripQuery extends Repository<Trip, Long> {

    String PUBLIC = "t.published = true and t.status = com.vietmate.itinerary.entity.TripStatus.UPCOMING"
            + " and t.startDate > :today"
            + " and not exists (select c.id from TripCriteriaView c where c.tripId = t.id and c.openSlots <= 0)";

    @Query("select t from Trip t where " + PUBLIC
            + " and (:text is null or lower(t.destination) like :text or lower(t.title) like :text)"
            + " and (:fromDate is null or t.startDate >= :fromDate)"
            + " and (:toDate is null or t.startDate <= :toDate)"
            + " and (:style is null or t.travelStyle = :style)"
            + " and (:minBudget is null or t.budget >= :minBudget)"
            + " and (:maxBudget is null or t.budget <= :maxBudget)"
            + " and (:minRating is null or (select avg(r.rating) from CompanionReview r where r.revieweeId = t.ownerId) >= :minRating)")
    Page<Trip> search(@Param("today") LocalDate today, @Param("text") String text, @Param("fromDate") LocalDate fromDate,
                      @Param("toDate") LocalDate toDate, @Param("style") TripTravelStyle style,
                      @Param("minBudget") BigDecimal minBudget, @Param("maxBudget") BigDecimal maxBudget,
                      @Param("minRating") Double minRating, Pageable pageable);

    @Query("select t from Trip t where t.id = :id and " + PUBLIC)
    Optional<Trip> findPublic(@Param("id") Long id, @Param("today") LocalDate today);

    @Query("select t from Trip t where t.id in :ids and " + PUBLIC)
    List<Trip> findPublic(@Param("ids") Collection<Long> ids, @Param("today") LocalDate today);

    @Query("select t from Trip t where t.id in :ids")
    List<Trip> findAllById(@Param("ids") Collection<Long> ids);

    /**
     * JOB-04: a trip leaves the public list once it is no longer UPCOMING or has started
     * (nobody can join it any more). Returns the number of trips switched off.
     */
    @Modifying
    @Query("update Trip t set t.published = false where t.published = true "
            + "and (t.status <> com.vietmate.itinerary.entity.TripStatus.UPCOMING or t.startDate <= :today)")
    int unpublishStarted(@Param("today") LocalDate today);

    /** JOB-04 (DR-12): a trip stays published only while it has open places. */
    @Modifying
    @Query(value = "UPDATE trips t JOIN trip_criteria c ON c.trip_id = t.id SET t.is_published = FALSE "
            + "WHERE t.is_published = TRUE AND c.open_slots = 0", nativeQuery = true)
    int unpublishFull();
}
