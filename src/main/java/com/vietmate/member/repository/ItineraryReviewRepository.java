package com.vietmate.member.repository;

import com.vietmate.member.entity.ItineraryReview;
import com.vietmate.member.entity.ReviewStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ItineraryReviewRepository extends JpaRepository<ItineraryReview, Long> {

    Optional<ItineraryReview> findFirstByTripIdOrderByVersionDesc(Long tripId);

    List<ItineraryReview> findByTripIdAndStatus(Long tripId, ReviewStatus status);
}
