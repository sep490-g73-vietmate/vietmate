package com.vietmate.member.repository;

import com.vietmate.member.entity.Invitation;
import com.vietmate.member.entity.InvitationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    List<Invitation> findByTripIdAndStatusOrderByIdDesc(Long tripId, InvitationStatus status);

    Optional<Invitation> findByTokenHash(String tokenHash);

    @Query("select i from Invitation i where i.status = :status and (i.inviteeId = :userId or lower(i.inviteeEmail) = lower(:email)) order by i.id desc")
    List<Invitation> findForInvitee(@Param("userId") Long userId, @Param("email") String email, @Param("status") InvitationStatus status);

    boolean existsByTripIdAndInviteeIdAndStatus(Long tripId, Long inviteeId, InvitationStatus status);

    boolean existsByTripIdAndInviteeEmailIgnoreCaseAndStatus(Long tripId, String inviteeEmail, InvitationStatus status);
}
