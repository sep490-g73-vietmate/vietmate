package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.dto.NoteForm;
import com.vietmate.groupplan.entity.GroupNote;
import com.vietmate.groupplan.repository.GroupNoteRepository;
import com.vietmate.groupplan.service.impl.GroupNoteServiceImpl;
import com.vietmate.groupplan.service.impl.GroupPlanMessages;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** UC077 – UC080 group notes (W10 3.9): DR-50 ACTIVE members, GBR-02 author or Trip Owner. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GroupNoteServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;
    private static final Long BINH = 2L;   // author of the note
    private static final Long CHI = 3L;    // another ACTIVE member
    private static final Long LEFT = 4L;   // left the trip
    private static final Long NOTE = 70L;

    @Mock GroupNoteRepository noteRepository;
    @Mock TripPermissionService permissionService;
    @Mock CurrentUserService currentUserService;

    private GroupNoteServiceImpl service;
    private GroupNote note;

    @BeforeEach
    void setUp() {
        service = new GroupNoteServiceImpl(noteRepository, permissionService, currentUserService);
        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, LEFT);
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        when(currentUserService.brief(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return new UserBrief(id, "u" + id, "Người " + id, "u" + id + "@vm.vn", null, false);
        });
        when(noteRepository.save(any())).thenAnswer(inv -> {
            GroupNote n = inv.getArgument(0);
            if (n.getId() == null) n.setId(NOTE);
            return n;
        });
        note = new GroupNote(TRIP, BINH, "Wi-Fi homestay", "Mật khẩu: dalat2026");
        note.setId(NOTE);
        note.setUpdatedAt(LocalDateTime.of(2026, 11, 10, 20, 0));
        when(noteRepository.findByIdAndTripId(NOTE, TRIP)).thenReturn(Optional.of(note));
    }

    @Test
    @DisplayName("UC078 create: valid note is saved with trimmed title and content")
    void createValid() {
        assertThat(service.create(TRIP, CHI, new NoteForm("  Số khẩn cấp ", " 113, 114, 115 "))).isEqualTo(NOTE);

        ArgumentCaptor<GroupNote> saved = ArgumentCaptor.forClass(GroupNote.class);
        verify(noteRepository).save(saved.capture());
        assertThat(saved.getValue().getTitle()).isEqualTo("Số khẩn cấp");
        assertThat(saved.getValue().getContent()).isEqualTo("113, 114, 115");
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(CHI);
        assertThat(saved.getValue().getTripId()).isEqualTo(TRIP);
    }

    @Test
    @DisplayName("UC078 create: missing title (MSG02), title over 150 characters (MSG03) or missing content are refused")
    void createInvalid() {
        assertThatThrownBy(() -> service.create(TRIP, CHI, new NoteForm("  ", "nội dung")))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG02_NOTE_TITLE);
        assertThatThrownBy(() -> service.create(TRIP, CHI, new NoteForm("x".repeat(151), "nội dung")))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG03_NOTE_TITLE);
        assertThatThrownBy(() -> service.create(TRIP, CHI, new NoteForm("Tiêu đề", null)))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG02_NOTE_CONTENT);
        verify(noteRepository, never()).save(any());

        assertThat(service.create(TRIP, CHI, new NoteForm("x".repeat(150), "ok"))).isEqualTo(NOTE);
    }

    @Test
    @DisplayName("UC078 create: a member who left cannot add notes (DR-50)")
    void createNotMember() {
        assertThatThrownBy(() -> service.create(TRIP, LEFT, new NoteForm("A", "B"))).isInstanceOf(AccessDeniedException.class);
        verify(noteRepository, never()).save(any());
    }

    @Test
    @DisplayName("UC079 update: another member is refused (MSG07); the author may edit")
    void updateByOtherMember() {
        assertThatThrownBy(() -> service.update(TRIP, NOTE, CHI, new NoteForm("Đổi", "Đổi")))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG07_NOT_ALLOWED);
        assertThat(note.getTitle()).isEqualTo("Wi-Fi homestay");

        service.update(TRIP, NOTE, BINH, new NoteForm("Wi-Fi mới", "dalat2027"));
        assertThat(note.getTitle()).isEqualTo("Wi-Fi mới");
        assertThat(note.getContent()).isEqualTo("dalat2027");
    }

    @Test
    @DisplayName("UC080 delete: the Trip Owner may delete a note of another member; another member may not")
    void deleteByOwner() {
        assertThatThrownBy(() -> service.delete(TRIP, NOTE, CHI)).isInstanceOf(GroupPlanRuleException.class);
        verify(noteRepository, never()).delete(any());

        service.delete(TRIP, NOTE, OWNER);
        verify(noteRepository).delete(note);
    }

    @Test
    @DisplayName("UC077 view: newest first with who may manage; a member who left cannot view")
    void list() {
        GroupNote older = new GroupNote(TRIP, CHI, "Giờ xe", "7h sáng");
        older.setId(71L);
        when(noteRepository.findByTripIdOrderByUpdatedAtDescIdDesc(TRIP)).thenReturn(List.of(note, older));

        List<GroupBoardViews.Note> notes = service.list(TRIP, CHI);

        assertThat(notes).extracting(GroupBoardViews.Note::id).containsExactly(NOTE, 71L);
        assertThat(notes).extracting(GroupBoardViews.Note::authorName).containsExactly("Người 2", "Người 3");
        assertThat(notes).extracting(GroupBoardViews.Note::canManage).containsExactly(false, true);
        assertThat(service.list(TRIP, OWNER)).allMatch(GroupBoardViews.Note::canManage);
        assertThatThrownBy(() -> service.list(TRIP, LEFT)).isInstanceOf(AccessDeniedException.class);
    }
}
