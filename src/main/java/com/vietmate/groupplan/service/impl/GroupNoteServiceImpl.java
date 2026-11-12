package com.vietmate.groupplan.service.impl;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.dto.NoteForm;
import com.vietmate.groupplan.entity.GroupNote;
import com.vietmate.groupplan.repository.GroupNoteRepository;
import com.vietmate.groupplan.service.GroupNoteService;
import com.vietmate.groupplan.service.GroupPlanRuleException;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.vietmate.groupplan.service.impl.GroupPlanMessages.*;

/** Group notes (SCR-29, UC077 – UC080). Owner: Tỉnh. Permissions are checked here, not only by hiding buttons. */
@Service
public class GroupNoteServiceImpl implements GroupNoteService {

    private final GroupNoteRepository noteRepository;
    private final TripPermissionService permissionService;
    private final CurrentUserService currentUserService;

    public GroupNoteServiceImpl(GroupNoteRepository noteRepository, TripPermissionService permissionService,
                                CurrentUserService currentUserService) {
        this.noteRepository = noteRepository;
        this.permissionService = permissionService;
        this.currentUserService = currentUserService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupBoardViews.Note> list(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        boolean owner = permissionService.isOwner(tripId, userId);
        Map<Long, String> names = new HashMap<>();
        return noteRepository.findByTripIdOrderByUpdatedAtDescIdDesc(tripId).stream()
                .map(n -> new GroupBoardViews.Note(n.getId(), n.getTitle(), n.getContent(), n.getCreatedBy(),
                        names.computeIfAbsent(n.getCreatedBy(), this::name), n.getUpdatedAt(),
                        owner || n.getCreatedBy().equals(userId)))
                .toList();
    }

    @Override
    @Transactional
    public Long create(Long tripId, Long userId, NoteForm form) {
        permissionService.requireMember(tripId, userId);
        GroupNote note = new GroupNote(tripId, userId, title(form), content(form));
        return noteRepository.save(note).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public NoteForm editForm(Long tripId, Long noteId, Long userId) {
        GroupNote note = managed(tripId, noteId, userId);
        return new NoteForm(note.getTitle(), note.getContent());
    }

    @Override
    @Transactional
    public void update(Long tripId, Long noteId, Long userId, NoteForm form) {
        GroupNote note = managed(tripId, noteId, userId);
        note.setTitle(title(form));
        note.setContent(content(form));
        noteRepository.save(note);
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long noteId, Long userId) {
        noteRepository.delete(managed(tripId, noteId, userId));
    }

    /** ACTIVE member, the note of this trip, and the author or the Trip Owner (GBR-02). */
    private GroupNote managed(Long tripId, Long noteId, Long userId) {
        permissionService.requireMember(tripId, userId);
        GroupNote note = noteRepository.findByIdAndTripId(noteId, tripId)
                .orElseThrow(() -> new NotFoundException("Note " + noteId));
        if (!note.getCreatedBy().equals(userId) && !permissionService.isOwner(tripId, userId)) {
            throw new GroupPlanRuleException(MSG07_NOT_ALLOWED);
        }
        return note;
    }

    private static String title(NoteForm form) {
        return required(form == null ? null : form.getTitle(), MAX_NOTE_TITLE, MSG02_NOTE_TITLE, MSG03_NOTE_TITLE);
    }

    private static String content(NoteForm form) {
        return required(form == null ? null : form.getContent(), MAX_NOTE_CONTENT, MSG02_NOTE_CONTENT, MSG03_NOTE_CONTENT);
    }

    private String name(Long userId) {
        try {
            return currentUserService.brief(userId).fullName();
        } catch (RuntimeException e) {
            return "Thành viên";
        }
    }
}
