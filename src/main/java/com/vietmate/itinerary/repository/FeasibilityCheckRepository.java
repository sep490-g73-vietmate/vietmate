package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.FeasibilityCheck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FeasibilityCheckRepository extends JpaRepository<FeasibilityCheck, Long> {

    Optional<FeasibilityCheck> findTopByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    List<FeasibilityCheck> findByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    /** The last two checks: MSG73 when the map service failed in both (GBR-01). */
    List<FeasibilityCheck> findTop2ByTripIdOrderByCreatedAtDescIdDesc(Long tripId);
}

