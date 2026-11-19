package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.entity.ChecklistItem;
import com.vietmate.groupplan.repository.ChecklistItemRepository;
import com.vietmate.groupplan.service.impl.ChecklistServiceImpl;
import com.vietmate.groupplan.service.impl.GroupPlanMessages;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC091 – UC096 packing checklist (W10 3.10): DR-34 ACTIVE assignee, DR-50, GBR-02. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChecklistServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;
    private static final Long BINH = 2L;      // added the item
    private static final Long CHI = 3L;       // another ACTIVE member
    private static final Long LEFT = 4L;      // left the trip
    private static final Long STRANGER = 9L;  // never in the trip
    private static final Long ITEM = 80L;

    @Mock ChecklistItemRepository itemRepository;
    @Mock TripPermissionService permissionService;
    @Mock TripMemberService memberService;
    @Mock CurrentUserService currentUserService;
    @Mock ItineraryService itineraryService;
    @Mock NotificationService notificationService;

    private ChecklistServiceImpl service;
    private ChecklistItem item;

    @BeforeEach
    void setUp() {
        service = new ChecklistServiceImpl(itemRepository, permissionService, memberService, currentUserService,
                itineraryService, notificationService);
        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, LEFT);
        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, STRANGER);
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        for (Long m : List.of(OWNER, BINH, CHI)) {
            when(permissionService.isActiveMember(TRIP, m)).thenReturn(true);
        }
        when(memberService.list(eq(TRIP), anyLong())).thenReturn(List.of(member(OWNER, TripRole.OWNER),
                member(BINH, TripRole.MEMBER), member(CHI, TripRole.MEMBER)));
        when(currentUserService.brief(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return new UserBrief(id, "u" + id, "Người " + id, "u" + id + "@vm.vn", null, false);
        });
        when(itineraryService.brief(TRIP)).thenReturn(new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), null, false, 3));
        when(itemRepository.save(any())).thenAnswer(inv -> {
            ChecklistItem i = inv.getArgument(0);
            if (i.getId() == null) i.setId(ITEM);
            return i;
        });
        item = new ChecklistItem(TRIP, BINH, "Áo khoác");
        item.setId(ITEM);
        when(itemRepository.findByIdAndTripId(ITEM, TRIP)).thenReturn(Optional.of(item));
    }

    private static MemberView member(Long id, TripRole role) {
        return new MemberView(id, "Người " + id, "u" + id, null, role, LocalDateTime.of(2026, 10, 1, 8, 0), null);
    }

    @Test
    @DisplayName("UC092 add: any ACTIVE member adds an item; empty or over 200 characters is refused; a member who left cannot add")
    void add() {
        assertThat(service.add(TRIP, CHI, "  Sạc dự phòng ")).isEqualTo(ITEM);
        ArgumentCaptor<ChecklistItem> saved = ArgumentCaptor.forClass(ChecklistItem.class);
        verify(itemRepository).save(saved.capture());
        assertThat(saved.getValue().getItemName()).isEqualTo("Sạc dự phòng");
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(CHI);
        assertThat(saved.getValue().isCompleted()).isFalse();
        assertThat(saved.getValue().getAssignedTo()).isNull();

        assertThatThrownBy(() -> service.add(TRIP, CHI, " ")).isInstanceOf(GroupPlanRuleException.class)
                .hasMessage(GroupPlanMessages.MSG02_ITEM_NAME);
        assertThatThrownBy(() -> service.add(TRIP, CHI, "x".repeat(201))).isInstanceOf(GroupPlanRuleException.class)
                .hasMessage(GroupPlanMessages.MSG03_ITEM_NAME);
        assertThatThrownBy(() -> service.add(TRIP, LEFT, "Ô")).isInstanceOf(AccessDeniedException.class);
    }

    // ------------------------------------------------------------------ UC094 (W11-3.6, 17/11 comment)

    @Test
    @DisplayName("UC094 claim: any ACTIVE member takes an item nobody took; nobody is told; taking it again changes nothing")
    void claimFreeItem() {
        service.claim(TRIP, ITEM, CHI);
        assertThat(item.getAssignedTo()).isEqualTo(CHI);
        service.claim(TRIP, ITEM, CHI);
        assertThat(item.getAssignedTo()).isEqualTo(CHI);
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("UC094 claim: an item another member took is refused; an item of a member who left can be taken")
    void claimTakenItem() {
        item.setAssignedTo(BINH);
        assertThatThrownBy(() -> service.claim(TRIP, ITEM, CHI))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.UC094_TAKEN);
        assertThat(item.getAssignedTo()).isEqualTo(BINH);

        item.setAssignedTo(LEFT);
        service.claim(TRIP, ITEM, CHI);
        assertThat(item.getAssignedTo()).isEqualTo(CHI);
        assertThatThrownBy(() -> service.claim(TRIP, ITEM, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC094 release: only the member in charge gives the item back")
    void release() {
        item.setAssignedTo(CHI);
        assertThatThrownBy(() -> service.release(TRIP, ITEM, OWNER))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.UC094_NOT_YOURS);
        service.release(TRIP, ITEM, CHI);
        assertThat(item.getAssignedTo()).isNull();
    }

    @Test
    @DisplayName("UC094 assign: the Trip Owner names an ACTIVE member for a free item; that member is told")
    void ownerNamesAMember() {
        service.assign(TRIP, ITEM, OWNER, CHI);

        assertThat(item.getAssignedTo()).isEqualTo(CHI);
        verify(notificationService).notify(eq(CHI), eq(NotificationType.CHECKLIST), anyString(), contains("Áo khoác"),
                eq("/trips/10/group/checklist"));
    }

    @Test
    @DisplayName("UC094 assign: not the Trip Owner (even the creator) -> MSG07; no member chosen; outsider or member who left (DR-34)")
    void assignRefused() {
        assertThatThrownBy(() -> service.assign(TRIP, ITEM, BINH, CHI))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG07_NOT_ALLOWED);
        assertThatThrownBy(() -> service.assign(TRIP, ITEM, OWNER, null))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.UC094_CHOOSE_MEMBER);
        assertThatThrownBy(() -> service.assign(TRIP, ITEM, OWNER, STRANGER))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.DR34_NOT_MEMBER);
        assertThatThrownBy(() -> service.assign(TRIP, ITEM, OWNER, LEFT))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.DR34_NOT_MEMBER);
        assertThat(item.getAssignedTo()).isNull();
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("UC094 assign: an item a member already took is not given to another person")
    void assignTakenItem() {
        item.setAssignedTo(BINH);
        assertThatThrownBy(() -> service.assign(TRIP, ITEM, OWNER, CHI))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.UC094_TAKEN);
        assertThat(item.getAssignedTo()).isEqualTo(BINH);
        service.assign(TRIP, ITEM, OWNER, BINH);   // the same person: nothing changes, nobody told again
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("UC091 view flags: free item -> Nhận for all, Chỉ định for the owner; own item -> Bỏ nhận")
    void viewFlags() {
        ChecklistItem free = new ChecklistItem(TRIP, BINH, "Ô");
        free.setId(81L);
        ChecklistItem chis = new ChecklistItem(TRIP, BINH, "Sạc");
        chis.setId(82L);
        chis.setAssignedTo(CHI);
        when(itemRepository.findByTripIdOrderByCreatedAtAscIdAsc(TRIP)).thenReturn(List.of(free, chis));

        List<GroupBoardViews.Item> asOwner = service.checklist(TRIP, OWNER).items();
        assertThat(asOwner.get(0).canClaim()).isTrue();
        assertThat(asOwner.get(0).canDesignate()).isTrue();
        assertThat(asOwner.get(1).canDesignate()).isFalse();
        assertThat(asOwner.get(1).canClaim()).isFalse();

        List<GroupBoardViews.Item> asChi = service.checklist(TRIP, CHI).items();
        assertThat(asChi.get(0).canDesignate()).isFalse();
        assertThat(asChi.get(1).canRelease()).isTrue();
    }

    @Test
    @DisplayName("UC095 toggleDone: any ACTIVE member ticks the item done and back")
    void toggleDone() {
        assertThat(service.toggleDone(TRIP, ITEM, CHI)).isTrue();
        assertThat(item.isCompleted()).isTrue();
        assertThat(service.toggleDone(TRIP, ITEM, OWNER)).isFalse();
        assertThat(item.isCompleted()).isFalse();
        assertThatThrownBy(() -> service.toggleDone(TRIP, ITEM, LEFT)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC096 delete by another member is refused (MSG07); the creator and the Trip Owner may delete")
    void deleteByOtherMember() {
        assertThatThrownBy(() -> service.delete(TRIP, ITEM, CHI))
                .isInstanceOf(GroupPlanRuleException.class).hasMessage(GroupPlanMessages.MSG07_NOT_ALLOWED);
        verify(itemRepository, never()).delete(any());

        service.delete(TRIP, ITEM, OWNER);
        verify(itemRepository).delete(item);
    }

    @Test
    @DisplayName("UC093 rename: the creator may rename, another member may not")
    void rename() {
        assertThatThrownBy(() -> service.rename(TRIP, ITEM, CHI, "Áo mưa")).isInstanceOf(GroupPlanRuleException.class);
        service.rename(TRIP, ITEM, BINH, "Áo mưa");
        assertThat(item.getItemName()).isEqualTo("Áo mưa");
    }

    @Test
    @DisplayName("UC091 view: \"x/y mục đã xong\"; an item of a member who left shows as not assigned; outsiders cannot view")
    void viewProgressAndLeftMember() {
        item.setAssignedTo(CHI);
        ChecklistItem ofLeft = new ChecklistItem(TRIP, LEFT, "Đèn pin");
        ofLeft.setId(81L);
        ofLeft.setAssignedTo(LEFT);
        ofLeft.setCompleted(true);
        ChecklistItem third = new ChecklistItem(TRIP, OWNER, "Thuốc say xe");
        third.setId(82L);
        when(itemRepository.findByTripIdOrderByCreatedAtAscIdAsc(TRIP)).thenReturn(List.of(item, ofLeft, third));

        GroupBoardViews.Checklist list = service.checklist(TRIP, BINH);

        assertThat(list.progressLabel()).isEqualTo("1/3 mục đã xong");
        assertThat(list.percent()).isEqualTo(33);
        assertThat(list.items()).extracting(GroupBoardViews.Item::assigneeName).containsExactly("Người 3", null, null);
        assertThat(list.items().get(1).assigneeId()).isNull();          // "Chưa giao"
        assertThat(list.items().get(1).creatorName()).isEqualTo("Người 4");
        assertThat(list.items()).extracting(GroupBoardViews.Item::canManage).containsExactly(true, false, false);
        assertThatThrownBy(() -> service.checklist(TRIP, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }
}
