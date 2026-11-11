package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.FeasibilityCheck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FeasibilityCheckRepository extends JpaRepository<FeasibilityCheck, Long> {

    Optional<FeasibilityCheck> findTopByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    List<FeasibilityCheck> findByTripIdOrderByCreatedAtDescIdDesc(Long tripId);
}

