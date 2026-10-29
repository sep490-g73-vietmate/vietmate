package com.vietmate.place.repository;

import com.vietmate.place.entity.LocationShare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface LocationShareRepository extends JpaRepository<LocationShare, Long> {

    Optional<LocationShare> findByTripIdAndUserId(Long tripId, Long userId);

    List<LocationShare> findByTripIdAndActiveTrue(Long tripId);

    /** JOB-05: positions are kept only while sharing is on and the trip is ONGOING (GBR-12). */
    @Modifying
    @Query(value = """
            DELETE ls FROM location_shares ls JOIN trips t ON t.id = ls.trip_id
            WHERE ls.is_active = FALSE OR t.status <> 'ONGOING'""", nativeQuery = true)
    int deleteNotNeeded();
}
