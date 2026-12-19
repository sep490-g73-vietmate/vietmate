package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.PollForm;
import com.vietmate.groupplan.dto.PollViews;

/**
 * Group polls of a trip (SCR-28, UC071 – UC076). Owner: Tỉnh, module keeper: Long.
 * <ul>
 *   <li>Every method needs an ACTIVE member of the trip (DR-33); others get {@link org.springframework.security.access.AccessDeniedException} (403).</li>
 *   <li>A poll has at least two different choices (DR-33).</li>
 *   <li>One vote per member; voting again changes the choice (DR-32). A CLOSED poll takes no votes.</li>
 *   <li>Only the creator or the Trip Owner edits, closes or deletes a poll (GBR-02); editing only while nobody has voted.</li>
 * </ul>
 * Rule violations throw {@link PollRuleException} with the message for the user.
 */
public interface PollService {

    /** UC071: the polls of the trip, newest first, with votes, percentages and the viewer's choice. */
    PollViews.Page page(Long tripId, Long userId);

    /** UC072: creates an OPEN poll and tells the other members. Returns the new poll id. */
    Long create(Long tripId, Long userId, PollForm form);

    /** UC073: the current question and choices for the edit form. */
    PollForm editForm(Long tripId, Long pollId, Long userId);

    /** UC073: changes the question and choices while nobody has voted. */
    void update(Long tripId, Long pollId, Long userId, PollForm form);

    /** UC074: CLOSED, with closed_at. */
    void close(Long tripId, Long pollId, Long userId);

    /** UC075: deletes the poll with its choices and votes. */
    void delete(Long tripId, Long pollId, Long userId);

    /** UC076: the member's vote; voting again moves it to the new choice. */
    void vote(Long tripId, Long pollId, Long optionId, Long userId);
}
