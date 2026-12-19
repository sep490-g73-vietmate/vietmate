package com.vietmate.member.repository;

import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TripMemberRepository extends JpaRepository<TripMember, Long> {

    Optional<TripMember> findByTripIdAndUserId(Long tripId, Long userId);

    long countByTripIdAndStatus(Long tripId, MemberStatus status);

    /** DEF-63: locking read, so a join that waited for the trip lock counts the members committed by the joins before it. */
    @Query(value = "select count(*) from trip_members where trip_id = :tripId and status = 'ACTIVE' for update", nativeQuery = true)
    long countActiveForUpdate(@Param("tripId") Long tripId);

    List<TripMember> findByTripIdAndStatus(Long tripId, MemberStatus status);

    /** Whether the two users are ACTIVE members of a same trip (UC014 invite permission TRIP_MEMBERS). */
    @Query("select count(a) > 0 from TripMember a, TripMember b where a.tripId = b.tripId and a.userId = :first and b.userId = :second "
            + "and a.status = com.vietmate.member.entity.MemberStatus.ACTIVE and b.status = com.vietmate.member.entity.MemberStatus.ACTIVE")
    boolean shareActiveTrip(@Param("first") Long first, @Param("second") Long second);

    @Query("select m.tripId from TripMember m where m.userId = :userId and m.status = :status")
    List<Long> findTripIds(@Param("userId") Long userId, @Param("status") MemberStatus status);
}
