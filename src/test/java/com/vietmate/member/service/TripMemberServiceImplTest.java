package com.vietmate.member.service;

import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.MemberSuggestion;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.MemberSuggestionRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.impl.TripMemberServiceImpl;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** UC064 suggest a member, UC065 leave, UC111 remove (GBR-11, GBR-18). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripMemberServiceImplTest {

    private static final Long OWNER = 1L;
    private static final Long MEMBER = 2L;
    private static final Long FRIEND = 3L;
    private static final Long TRIP = 10L;

    @Mock TripMemberRepository memberRepository;
    @Mock MemberSuggestionRepository suggestionRepository;
    @Mock TripPermissionService permissionService;
    @Mock CurrentUserService currentUserService;
    @Mock CompanionReviewRepository reviewRepository;
    @Mock ItineraryService itineraryService;
    @Mock InvitationService invitationService;
    @Mock NotificationService notificationService;
    @Mock OwnerElectionService electionService;

    private TripMemberServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TripMemberServiceImpl(memberRepository, suggestionRepository, permissionService, currentUserService,
                reviewRepository, itineraryService, invitationService, notificationService, electionService, Optional.empty());
        when(currentUserService.brief(OWNER)).thenReturn(new UserBrief(OWNER, "an", "An", "an@vietmate.vn", null, true));
        when(currentUserService.brief(MEMBER)).thenReturn(new UserBrief(MEMBER, "binh", "Bình", "binh@vietmate.vn", null, true));
        UserBrief friend = new UserBrief(FRIEND, "giang", "Giang", "giang@vietmate.vn", null, false);
        when(currentUserService.brief(FRIEND)).thenReturn(friend);
        when(currentUserService.findByUsername("giang")).thenReturn(Optional.of(friend));
        when(itineraryService.brief(TRIP)).thenReturn(trip(TripStatus.UPCOMING, LocalDate.now().plusDays(5)));
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        when(suggestionRepository.save(any())).thenAnswer(i -> { MemberSuggestion s = i.getArgument(0); s.setId(99L); return s; });
    }

    @Test
    void aMemberSuggestsARegisteredUserAndTheOwnerIsTold() {
        Long id = service.suggest(TRIP, MEMBER, " giang ", "Bạn thân của mình");

        assertThat(id).isEqualTo(99L);
        ArgumentCaptor<MemberSuggestion> saved = ArgumentCaptor.forClass(MemberSuggestion.class);
        verify(suggestionRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(FRIEND);
        assertThat(saved.getValue().getSuggestedBy()).isEqualTo(MEMBER);
        assertThat(saved.getValue().getType()).isEqualTo("SUGGESTION");
        assertThat(saved.getValue().getStatus()).isEqualTo("PENDING");
        verify(notificationService).notify(eq(OWNER), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
    }

    @Test
    void suggestionsAreRefusedForTheOwnerUnknownUsersMembersAndDuplicates() {
        assertThatThrownBy(() -> service.suggest(TRIP, OWNER, "giang", null)).isInstanceOf(MemberRuleException.class);
        assertThatThrownBy(() -> service.suggest(TRIP, MEMBER, "nobody", null))
                .isInstanceOf(MemberRuleException.class).hasMessageContaining("Không tìm thấy");
        when(permissionService.isActiveMember(TRIP, FRIEND)).thenReturn(true);
        assertThatThrownBy(() -> service.suggest(TRIP, MEMBER, "giang", null))
                .isInstanceOf(MemberRuleException.class).hasMessageContaining("đã là thành viên");
        when(permissionService.isActiveMember(TRIP, FRIEND)).thenReturn(false);
        when(suggestionRepository.existsPending(TRIP, FRIEND)).thenReturn(true);
        assertThatThrownBy(() -> service.suggest(TRIP, MEMBER, "giang", null)).isInstanceOf(MemberRuleException.class);
        verify(suggestionRepository, never()).save(any());
    }

    @Test
    void suggestionsAreRefusedOnceTheTripHasStarted() {
        when(itineraryService.brief(TRIP)).thenReturn(trip(TripStatus.ONGOING, LocalDate.now()));
        assertThatThrownBy(() -> service.suggest(TRIP, MEMBER, "giang", null))
                .isInstanceOf(MemberRuleException.class).hasMessageContaining("bắt đầu");
    }

    @Test
    void approvingASuggestionInvitesThePersonAndTellsTheMember() {
        MemberSuggestion s = new MemberSuggestion(TRIP, FRIEND, MEMBER, "hi");
        when(suggestionRepository.findSuggestion(5L, TRIP)).thenReturn(Optional.of(s));

        service.approveSuggestion(TRIP, 5L, OWNER, "http://localhost");

        verify(invitationService).invite(TRIP, OWNER, "giang", "hi", "http://localhost");
        assertThat(s.getStatus()).isEqualTo("APPROVED");
        assertThat(s.getRespondedAt()).isNotNull();
        verify(notificationService).notify(eq(MEMBER), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
    }

    @Test
    void rejectingASuggestionTellsTheMemberAndAHandledOneCannotBeDecidedAgain() {
        MemberSuggestion s = new MemberSuggestion(TRIP, FRIEND, MEMBER, null);
        when(suggestionRepository.findSuggestion(5L, TRIP)).thenReturn(Optional.of(s));

        service.rejectSuggestion(TRIP, 5L, OWNER);

        assertThat(s.getStatus()).isEqualTo("REJECTED");
        verify(invitationService, never()).invite(any(), any(), any(), any(), any());
        assertThatThrownBy(() -> service.approveSuggestion(TRIP, 5L, OWNER, ""))
                .isInstanceOf(MemberRuleException.class).hasMessageContaining("đã được xử lý");
    }

    @Test
    void onlyTheOwnerDecidesSuggestions() {
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(TRIP, MEMBER);
        assertThatThrownBy(() -> service.rejectSuggestion(TRIP, 5L, MEMBER)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.pendingSuggestions(TRIP, MEMBER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aMemberLeavesAndTheOwnerIsTold() {
        TripMember m = new TripMember(TRIP, MEMBER, TripRole.MEMBER);
        when(memberRepository.findByTripIdAndUserId(TRIP, MEMBER)).thenReturn(Optional.of(m));

        assertThat(service.leave(TRIP, MEMBER)).isTrue();

        assertThat(m.getStatus()).isEqualTo(MemberStatus.LEFT);
        assertThat(m.getLeftAt()).isNotNull();
        verify(memberRepository).save(m);
        verify(notificationService).notify(eq(OWNER), eq(NotificationType.SYSTEM), anyString(), anyString(), anyString());
    }

    @Test
    void theOwnerDoesNotLeaveDirectlyButOpensTheNewOwnerVote() {
        assertThat(service.leave(TRIP, OWNER)).isFalse();
        verify(electionService).start(TRIP, OWNER);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void theOwnerRemovesAMemberButNotHimselfAndNotAfterTheTrip() {
        TripMember m = new TripMember(TRIP, MEMBER, TripRole.MEMBER);
        when(memberRepository.findByTripIdAndUserId(TRIP, MEMBER)).thenReturn(Optional.of(m));

        service.remove(TRIP, MEMBER, OWNER);

        assertThat(m.getStatus()).isEqualTo(MemberStatus.REMOVED);
        verify(notificationService).notify(eq(MEMBER), eq(NotificationType.SYSTEM), anyString(), anyString(), anyString());
        assertThatThrownBy(() -> service.remove(TRIP, OWNER, OWNER)).isInstanceOf(MemberRuleException.class);
        when(itineraryService.brief(TRIP)).thenReturn(trip(TripStatus.COMPLETED, LocalDate.now().minusDays(9)));
        assertThatThrownBy(() -> service.remove(TRIP, MEMBER, OWNER)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void removingSomeoneWhoIsNotActiveIsRefused() {
        TripMember m = new TripMember(TRIP, MEMBER, TripRole.MEMBER);
        m.setStatus(MemberStatus.LEFT);
        when(memberRepository.findByTripIdAndUserId(TRIP, MEMBER)).thenReturn(Optional.of(m));
        assertThatThrownBy(() -> service.remove(TRIP, MEMBER, OWNER)).isInstanceOf(AccessDeniedException.class);
    }

    private static TripBrief trip(TripStatus status, LocalDate start) {
        return new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt", start, start.plusDays(2), status, true, 4);
    }
}
