package com.vietmate.member.dto;

import com.vietmate.member.entity.InvitationStatus;
import com.vietmate.member.entity.InvitationType;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** An invitation with the trip it leads to (SCR-17, SCR-18). */
public record InvitationView(Long id, Long tripId, String tripTitle, String destination, LocalDate startDate, LocalDate endDate,
                             String inviterName, InvitationType type, String invitee, String message,
                             LocalDateTime expiresAt, InvitationStatus status, boolean usable) {
}
