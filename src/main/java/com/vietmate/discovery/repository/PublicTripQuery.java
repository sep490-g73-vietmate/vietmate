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

    /**
     * Budget range of one person (UC027, DR-11): budget_min – budget_max; a trip saved before 17/11 only has the group
     * total, so both ends are the total divided by the party size (W11-3.4).
     */
    String PER_PERSON_MAX = "coalesce(t.budgetMax, t.budget / t.partySize)";
    String PER_PERSON_MIN = "coalesce(t.budgetMin, t.budgetMax, t.budget / t.partySize)";

    /**
     * UC006 step 4 filters. The budget filter is a range per person too: a trip is shown when its range overlaps the
     * one asked (its upper value not below "Từ", its lower value not above "Đến"); trips without a budget only when no
     * budget is asked.
     */
    String FILTERS = " and (:text is null or lower(t.destination) like :text or lower(t.title) like :text)"
            + " and (:fromDate is null or t.startDate >= :fromDate)"
            + " and (:toDate is null or t.startDate <= :toDate)"
            + " and (:style is null or t.travelStyle = :style)"
            + " and (:minBudget is null or " + PER_PERSON_MAX + " >= :minBudget)"
            + " and (:maxBudget is null or " + PER_PERSON_MIN + " <= :maxBudget)"
            + " and (:minRating is null or (select avg(r.rating) from CompanionReview r where r.revieweeId = t.ownerId) >= :minRating)";

    @Query("select t from Trip t where " + PUBLIC + FILTERS)
    Page<Trip> search(@Param("today") LocalDate today, @Param("text") String text, @Param("fromDate") LocalDate fromDate,
                      @Param("toDate") LocalDate toDate, @Param("style") TripTravelStyle style,
                      @Param("minBudget") BigDecimal minBudget, @Param("maxBudget") BigDecimal maxBudget,
                      @Param("minRating") Double minRating, Pageable pageable);

    /** Same filters as {@link #search}, cheapest per person first (by the lower value of the range); no budget last. */
    @Query(value = "select t from Trip t where " + PUBLIC + FILTERS
            + " order by case when " + PER_PERSON_MIN + " is null then 1 else 0 end, " + PER_PERSON_MIN + ", "
            + PER_PERSON_MAX + ", t.startDate, t.id",
            countQuery = "select count(t) from Trip t where " + PUBLIC + FILTERS)
    Page<Trip> searchCheapestPerPerson(@Param("today") LocalDate today, @Param("text") String text,
                                       @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate,
                                       @Param("style") TripTravelStyle style, @Param("minBudget") BigDecimal minBudget,
                                       @Param("maxBudget") BigDecimal maxBudget, @Param("minRating") Double minRating,
                                       Pageable pageable);

    @Query("select t from Trip t where t.id = :id and " + PUBLIC)
    Optional<Trip> findPublic(@Param("id") Long id, @Param("today") LocalDate today);

    @Query("select t from Trip t where t.id in :ids and " + PUBLIC)
    List<Trip> findPublic(@Param("ids") Collection<Long> ids, @Param("today") LocalDate today);

    @Query("select t from Trip t where t.id in :ids")
    List<Trip> findAllById(@Param("ids") Collection<Long> ids);

    /** JOB-04 (UC047): ids of published trips whose start date is today or earlier, unpublished batch by batch. */
    @Query("select t.id from Trip t where t.published = true and t.startDate <= :today order by t.id")
    List<Long> findPublishedStartedIds(@Param("today") LocalDate today);

    /** JOB-04: unpublishes one batch; a trip already unpublished is not counted again. */
    @Modifying
    @Query("update Trip t set t.published = false where t.id in :ids and t.published = true")
    int unpublish(@Param("ids") Collection<Long> ids);
}
