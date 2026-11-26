package com.vietmate.discovery.repository;

import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    /**
     * JOB-02 (GBR-03, DR-16): ids of PENDING requests sent before {@code before} (72 hours ago) or of trips that have
     * started, oldest first. They are then expired batch by batch.
     */
    @Query("select r.id from JoinRequest r where r.status = com.vietmate.discovery.entity.JoinRequestStatus.PENDING"
            + " and (r.createdAt < :before or exists (select t.id from Trip t where t.id = r.tripId and t.startDate <= :today))"
            + " order by r.id")
    List<Long> findDueIds(@Param("before") LocalDateTime before, @Param("today") LocalDate today);
}
