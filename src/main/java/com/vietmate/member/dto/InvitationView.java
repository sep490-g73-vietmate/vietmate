package com.vietmate.member.dto;

import com.vietmate.member.entity.InvitationStatus;
import com.vietmate.member.entity.InvitationType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * An invitation with the trip it leads to (SCR-17, SCR-18). UC020 step 2: the person also sees the Trip Owner
 * (name, avatar, verified, rating) and the trip (dates or number of days, members / party size, budget range per
 * person, short itinerary) before answering.
 */
public record InvitationView(Long id, Long tripId, String tripTitle, String destination, LocalDate startDate, LocalDate endDate,
                             String inviterName, InvitationType type, String invitee, String message,
                             LocalDateTime expiresAt, InvitationStatus status, boolean usable,
                             Owner owner, String duration, int members, int partySize,
                             BigDecimal budgetMin, BigDecimal budgetMax, List<String> dayLines) {

    /** The Trip Owner as the invited person sees them. */
    public record Owner(Long userId, String fullName, String avatarUrl, boolean verified, Double rating) {
        public String initial() {
            return fullName == null || fullName.isBlank() ? "?" : fullName.substring(0, 1).toUpperCase();
        }
    }

    /** Older callers without the owner and trip facts. */
    public InvitationView(Long id, Long tripId, String tripTitle, String destination, LocalDate startDate, LocalDate endDate,
                          String inviterName, InvitationType type, String invitee, String message,
                          LocalDateTime expiresAt, InvitationStatus status, boolean usable) {
        this(id, tripId, tripTitle, destination, startDate, endDate, inviterName, type, invitee, message, expiresAt, status,
                usable, null, null, 0, 0, null, null, List.of());
    }

    public boolean hasDates() {
        return startDate != null && endDate != null;
    }
}
