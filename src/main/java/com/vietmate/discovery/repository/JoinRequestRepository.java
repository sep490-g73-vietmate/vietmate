package com.vietmate.discovery.repository;

import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface JoinRequestRepository extends JpaRepository<JoinRequest, Long> {

    Optional<JoinRequest> findFirstByTripIdAndUserIdOrderByCreatedAtDesc(Long tripId, Long userId);

    boolean existsByTripIdAndUserIdAndStatus(Long tripId, Long userId, JoinRequestStatus status);

    List<JoinRequest> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<JoinRequest> findByTripIdOrderByCreatedAtDesc(Long tripId);

    List<JoinRequest> findByUserIdAndTripIdIn(Long userId, Collection<Long> tripIds);

    Optional<JoinRequest> findByIdAndTripId(Long id, Long tripId);

    /**
     * The request with a write lock (SELECT ... FOR UPDATE) for approving or rejecting it (R4 II.7.3): two clicks at the
     * same time are handled one after the other, so a request is decided once and never takes two places.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from JoinRequest r where r.id = :id and r.tripId = :tripId")
    Optional<JoinRequest> findByIdForUpdate(@Param("id") Long id, @Param("tripId") Long tripId);

    long countByTripIdAndStatus(Long tripId, JoinRequestStatus status);

    /** JOB-02 (GBR-03): every PENDING request sent before {@code before} becomes EXPIRED. */
    @Modifying
    @Query("update JoinRequest r set r.status = com.vietmate.discovery.entity.JoinRequestStatus.EXPIRED, r.updatedAt = :now "
            + "where r.status = com.vietmate.discovery.entity.JoinRequestStatus.PENDING and r.createdAt < :before")
    int expireSentBefore(@Param("before") LocalDateTime before, @Param("now") LocalDateTime now);

    /** JOB-02 (DR-16): PENDING requests of trips that have started expire too. */
    @Modifying
    @Query(value = "UPDATE join_requests jr JOIN trips t ON t.id = jr.trip_id SET jr.status = 'EXPIRED' "
            + "WHERE jr.status = 'PENDING' AND t.start_date <= :today", nativeQuery = true)
    int expireForStartedTrips(@Param("today") LocalDate today);
}
