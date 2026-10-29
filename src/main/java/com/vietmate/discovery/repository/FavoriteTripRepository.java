package com.vietmate.discovery.repository;

import com.vietmate.discovery.entity.FavoriteTrip;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FavoriteTripRepository extends JpaRepository<FavoriteTrip, Long> {

    Optional<FavoriteTrip> findByUserIdAndTripId(Long userId, Long tripId);

    List<FavoriteTrip> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("select f.tripId from FavoriteTrip f where f.userId = :userId")
    List<Long> findTripIds(@Param("userId") Long userId);
}
