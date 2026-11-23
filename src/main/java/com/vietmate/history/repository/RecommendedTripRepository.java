package com.vietmate.history.repository;

import com.vietmate.history.entity.RecommendedTrip;
import com.vietmate.history.entity.RecommendedTripStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecommendedTripRepository extends JpaRepository<RecommendedTrip, Long> {

    Optional<RecommendedTrip> findByTripId(Long tripId);

    boolean existsByTripId(Long tripId);

    void deleteByTripId(Long tripId);

    List<RecommendedTrip> findByStatusOrderByCreatedAtDesc(RecommendedTripStatus status);

    List<RecommendedTrip> findBySharedByOrderByCreatedAtDesc(Long sharedBy);
}
