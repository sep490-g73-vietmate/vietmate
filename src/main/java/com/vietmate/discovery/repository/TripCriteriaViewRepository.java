package com.vietmate.discovery.repository;

import com.vietmate.discovery.entity.TripCriteriaView;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TripCriteriaViewRepository extends JpaRepository<TripCriteriaView, Long> {

    Optional<TripCriteriaView> findByTripId(Long tripId);

    List<TripCriteriaView> findByTripIdIn(Collection<Long> tripIds);

    /**
     * Takes one open slot in a single statement, so two owners' clicks can never overfill the trip.
     * Returns 1 when a slot was taken, 0 when the trip is full.
     */
    @Modifying
    @Query(value = "UPDATE trip_criteria SET open_slots = open_slots - 1 WHERE trip_id = :tripId AND open_slots > 0",
            nativeQuery = true)
    int takeSlot(@Param("tripId") Long tripId);
}
