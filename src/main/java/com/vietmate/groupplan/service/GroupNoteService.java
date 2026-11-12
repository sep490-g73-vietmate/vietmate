package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.dto.NoteForm;

import java.util.List;

/**
 * Group notes of a trip (SCR-29, UC077 – UC080). Owner: Tỉnh, module keeper: Long.
 * Only ACTIVE members (DR-50); only the author or the Trip Owner edits and deletes (GBR-02).
 * Others get {@link org.springframework.security.access.AccessDeniedException} (not a member) or
 * {@link GroupPlanRuleException} with the message for the user.
 */
public interface GroupNoteService {

    /** UC077: notes of the trip, most recently updated first. */
    List<GroupBoardViews.Note> list(Long tripId, Long userId);

    /** UC078: title required, at most 150 characters; content required. Returns the new note id. */
    Long create(Long tripId, Long userId, NoteForm form);

    /** UC079: the note for the edit form. */
    NoteForm editForm(Long tripId, Long noteId, Long userId);

    /** UC079. */
    void update(Long tripId, Long noteId, Long userId, NoteForm form);

    /** UC080 (the page asks MSG09 first). */
    void delete(Long tripId, Long noteId, Long userId);
}
