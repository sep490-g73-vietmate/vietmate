package com.vietmate.member.service;

import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.SuggestionView;

import java.util.List;

/** Trip members (UC063 – UC065, UC111). Owner: Bắc. */
public interface TripMemberService {

    /** UC063: the ACTIVE members of a trip, the owner first. */
    List<MemberView> list(Long tripId, Long userId);

    /** UC064: a member suggests a registered user by username or email (GBR-18). */
    Long suggest(Long tripId, Long userId, String target, String message);

    /** UC064: the pending suggestions, only for the Trip Owner (GBR-18). */
    List<SuggestionView> pendingSuggestions(Long tripId, Long ownerId);

    /** UC064: the owner accepts a suggestion; an invitation is sent to the suggested person (GBR-18). */
    void approveSuggestion(Long tripId, Long suggestionId, Long ownerId, String baseUrl);

    /** UC064: the owner rejects a suggestion; the member who suggested is told. */
    void rejectSuggestion(Long tripId, Long suggestionId, Long ownerId);

    /**
     * UC065: a member leaves the trip. The Trip Owner does not leave directly: a new-owner vote opens instead (BR-11, UC066).
     *
     * @return true when the user has left, false when a new-owner vote was opened
     */
    boolean leave(Long tripId, Long userId);

    /** UC111: the Trip Owner removes a member. */
    void remove(Long tripId, Long memberUserId, Long ownerId);
}
