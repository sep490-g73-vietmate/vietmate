package com.vietmate.ai.repository;

import com.vietmate.ai.entity.AiPlaceReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiPlaceReviewRepository extends JpaRepository<AiPlaceReview, Long> {

    boolean existsByTripIdAndGooglePlaceIdAndUserId(Long tripId, String googlePlaceId, Long userId);

    List<AiPlaceReview> findByUserIdOrderByCreatedAtDesc(Long userId);
}
