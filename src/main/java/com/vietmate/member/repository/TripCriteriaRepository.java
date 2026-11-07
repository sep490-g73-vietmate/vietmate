package com.vietmate.member.repository;

import com.vietmate.member.entity.TripCriteria;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TripCriteriaRepository extends JpaRepository<TripCriteria, Long> {

    Optional<TripCriteria> findByTripId(Long tripId);

    /** Takes one place in a single statement; returns 0 when none is left (DR-15). */
    @Modifying
    @Query(value = "UPDATE trip_criteria SET open_slots = open_slots - 1 WHERE trip_id = :tripId AND open_slots > 0", nativeQuery = true)
    int takeSlot(@Param("tripId") Long tripId);
}
