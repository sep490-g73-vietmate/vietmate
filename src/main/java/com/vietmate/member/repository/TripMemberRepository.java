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

    @Query("select m.tripId from TripMember m where m.userId = :userId and m.status = :status")
    List<Long> findTripIds(@Param("userId") Long userId, @Param("status") MemberStatus status);
}
