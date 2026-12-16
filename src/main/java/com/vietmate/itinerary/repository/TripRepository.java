package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.Trip;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TripRepository extends JpaRepository<Trip, Long> {

    List<Trip> findByIdInOrderByStartDateDesc(Collection<Long> ids);

    Optional<Trip> findByShareTokenHash(String shareTokenHash);

    /** DEF-63: Row lock on trip when concurrent join/link accepts race for the last slot. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trip t WHERE t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);
}
