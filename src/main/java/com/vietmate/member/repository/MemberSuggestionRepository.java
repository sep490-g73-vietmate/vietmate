package com.vietmate.member.repository;

import com.vietmate.member.entity.MemberSuggestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** SUGGESTION rows of join_requests (UC064, GBR-18). */
public interface MemberSuggestionRepository extends JpaRepository<MemberSuggestion, Long> {

    @Query("select s from MemberSuggestion s where s.tripId = :tripId and s.type = 'SUGGESTION' and s.status = 'PENDING' order by s.createdAt")
    List<MemberSuggestion> findPending(@Param("tripId") Long tripId);

    @Query("select count(s) > 0 from MemberSuggestion s where s.tripId = :tripId and s.userId = :userId and s.status = 'PENDING'")
    boolean existsPending(@Param("tripId") Long tripId, @Param("userId") Long userId);

    @Query("select s from MemberSuggestion s where s.id = :id and s.tripId = :tripId and s.type = 'SUGGESTION'")
    Optional<MemberSuggestion> findSuggestion(@Param("id") Long id, @Param("tripId") Long tripId);
}
