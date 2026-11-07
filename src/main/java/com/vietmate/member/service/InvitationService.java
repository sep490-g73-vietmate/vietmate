package com.vietmate.member.service;

import com.vietmate.member.dto.InvitationView;

import java.util.List;

/**
 * UC020 – UC022 respond to an invitation, UC104 – UC107 the Trip Owner invites, makes join links and withdraws them.
 * Email invitations and join links last 7 days; none can be used when the trip is full or has started (GBR-13, DR-46).
 */
public interface InvitationService {

    /** Invites by username or email (UC104, UC014). {@code baseUrl} starts the link sent by email. */
    void invite(Long tripId, Long ownerId, String target, String message, String baseUrl);

    /** Creates a join link and returns its token; only the hash is stored, so the token is shown once (UC105). */
    String createLink(Long tripId, Long ownerId);

    /** Cancels an unanswered invitation or revokes a join link (UC106, UC107). */
    void withdraw(Long tripId, Long invitationId, Long ownerId);

    List<InvitationView> pendingOfTrip(Long tripId, Long ownerId);

    List<InvitationView> pendingForUser(Long userId);

    InvitationView viewByToken(String token);

    /** Accepts an invitation addressed to the user (UC020) and returns the trip id. */
    Long accept(Long invitationId, Long userId);

    void decline(Long invitationId, Long userId);

    /** Joins through an email invitation or a join link (UC020, UC022) and returns the trip id. */
    Long acceptByToken(String token, Long userId);

    void declineByToken(String token, Long userId);
}
