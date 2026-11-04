package com.vietmate.groupplan.repository;

import com.vietmate.groupplan.entity.ActivitySuggestion;
import com.vietmate.groupplan.entity.SuggestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ActivitySuggestionRepository extends JpaRepository<ActivitySuggestion, Long> {

    List<ActivitySuggestion> findByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    Optional<ActivitySuggestion> findByIdAndTripId(Long id, Long tripId);

    long countByTripIdAndStatus(Long tripId, SuggestionStatus status);
}

