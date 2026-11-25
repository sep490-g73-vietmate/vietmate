package com.vietmate.ai.repository;

import com.vietmate.ai.entity.AiItineraryRating;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiItineraryRatingRepository extends JpaRepository<AiItineraryRating, Long> {

    Optional<AiItineraryRating> findByTripIdAndUserId(Long tripId, Long userId);

    boolean existsByTripIdAndUserId(Long tripId, Long userId);
}
