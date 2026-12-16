package com.vietmate.member.service;

import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.ReviewPage;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.ItineraryReview;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.ReviewDecision;
import com.vietmate.member.entity.ReviewStatus;
import com.vietmate.member.entity.ReviewVote;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.ItineraryReviewRepository;
import com.vietmate.member.repository.ReviewVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.impl.ItineraryReviewServiceImpl;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** UC103 submit, UC059 approve, UC060 request changes, GBR-22 closing rules. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ItineraryReviewServiceImplTest {

    private static final Long OWNER = 1L;
    private static final Long TRIP = 10L;
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 9, 0);

    @Mock ItineraryReviewRepository reviewRepository;
    @Mock ReviewVoteRepository voteRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripPermissionService permissionService;
    @Mock CurrentUserService currentUserService;
    @Mock ItineraryService itineraryService;
    @Mock FeasibilityService feasibilityService;
    @Mock NotificationService notificationService;

    private final List<ReviewVote> votes = new ArrayList<>();
    private ItineraryReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = service(NOW);
        when(itineraryService.brief(TRIP)).thenReturn(new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt",
                LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 22), TripStatus.UPCOMING, false, 4));
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        members(2L, 3L, 4L);
        for (long id = 1; id <= 4; id++) {
            when(currentUserService.brief(id)).thenReturn(new UserBrief(id, "u" + id, "User " + id, "u" + id + "@vietmate.vn", null, true));
        }
        when(voteRepository.findByReviewId(any())).thenAnswer(i -> List.copyOf(votes));
        when(voteRepository.findByReviewIdAndVoterId(any(), any())).thenAnswer(i -> votes.stream()
                .filter(v -> v.getVoterId().equals(i.getArgument(1))).findFirst());
        when(voteRepository.save(any())).thenAnswer(i -> { ReviewVote v = i.getArgument(0); if (!votes.contains(v)) votes.add(v); return v; });
    }

    private ItineraryReviewServiceImpl service(LocalDateTime now) {
        Clock clock = Clock.fixed(now.atZone(VN).toInstant(), VN);
        return new ItineraryReviewServiceImpl(reviewRepository, voteRepository, memberRepository, permissionService,
                currentUserService, itineraryService, feasibilityService, notificationService, Optional.of(clock));
    }

    private void members(Long... others) {
        List<TripMember> list = new ArrayList<>(List.of(new TripMember(TRIP, OWNER, TripRole.OWNER)));
        for (Long o : others) {
            list.add(new TripMember(TRIP, o, TripRole.MEMBER));
        }
        when(memberRepository.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenReturn(list);
    }

    private ItineraryReview openRound(LocalDateTime submitted) {
        ItineraryReview r = new ItineraryReview(TRIP, 1, OWNER, submitted);
        r.setId(7L);
        when(reviewRepository.findFirstByTripIdOrderByVersionDesc(TRIP)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void theOwnerSubmitsVersionOneAndEveryOtherMemberIsNotified() {
        when(reviewRepository.findFirstByTripIdOrderByVersionDesc(TRIP)).thenReturn(Optional.empty());

        service.submit(TRIP, OWNER);

        ArgumentCaptor<ItineraryReview> saved = ArgumentCaptor.forClass(ItineraryReview.class);
        verify(reviewRepository).save(saved.capture());
        assertThat(saved.getValue().getVersion()).isEqualTo(1);
        assertThat(saved.getValue().getStatus()).isEqualTo(ReviewStatus.OPEN);
        assertThat(saved.getValue().getDeadlineAt()).isEqualTo(NOW.plusHours(48));
        verify(notificationService, times(3)).notify(any(), eq(NotificationType.REVIEW), anyString(), anyString(), anyString());
        verify(notificationService, never()).notify(eq(OWNER), any(), any(), any(), any());
    }

    @Test
    void aNewVersionSupersedesTheOpenRound() {
        ItineraryReview old = openRound(NOW.minusHours(5));
        when(reviewRepository.findByTripIdAndStatus(TRIP, ReviewStatus.OPEN)).thenReturn(List.of(old));

        service.submit(TRIP, OWNER);

        assertThat(old.getStatus()).isEqualTo(ReviewStatus.SUPERSEDED);
        ArgumentCaptor<ItineraryReview> saved = ArgumentCaptor.forClass(ItineraryReview.class);
        verify(reviewRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(1).getVersion()).isEqualTo(2);
    }

    @Test
    void submittingIsRefusedWithErrorsWithoutOtherMembersOrForAMember() {
        when(feasibilityService.hasBlockingErrors(TRIP)).thenReturn(true);
        assertThatThrownBy(() -> service.submit(TRIP, OWNER)).isInstanceOf(MemberRuleException.class).hasMessageContaining("MSG70");
        when(feasibilityService.hasBlockingErrors(TRIP)).thenReturn(false);
        members();
        assertThatThrownBy(() -> service.submit(TRIP, OWNER)).isInstanceOf(MemberRuleException.class).hasMessageContaining("GBR-22");
        doThrow(new org.springframework.security.access.AccessDeniedException("owner only")).when(permissionService).requireOwner(TRIP, 2L);
        assertThatThrownBy(() -> service.submit(TRIP, 2L)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(reviewRepository, never()).save(any());
    }

    @Test
    void moreThanHalfApprovingConfirmsTheItinerary() {
        ItineraryReview r = openRound(NOW.minusHours(1));

        service.approve(TRIP, 2L);
        assertThat(r.getStatus()).isEqualTo(ReviewStatus.OPEN);   // 1 of 3
        service.approve(TRIP, 3L);                               // 2 of 3 > half

        assertThat(r.getStatus()).isEqualTo(ReviewStatus.CONFIRMED);
        assertThat(r.getClosedAt()).isEqualTo(NOW);
        verify(notificationService, times(4)).notify(any(), eq(NotificationType.REVIEW), eq("Lịch trình đã được chốt"), anyString(), anyString());
    }

    @Test
    void aChangeRequestNeedsAReasonAndSendsTheRoundBackToTheOwner() {
        ItineraryReview r = openRound(NOW.minusHours(1));
        assertThatThrownBy(() -> service.requestChanges(TRIP, 2L, "  ")).isInstanceOf(MemberRuleException.class).hasMessageContaining("lý do");
        assertThatThrownBy(() -> service.requestChanges(TRIP, 2L, "x".repeat(501))).isInstanceOf(MemberRuleException.class).hasMessageContaining("MSG03");

        service.requestChanges(TRIP, 2L, "Ngày 2 đi quá nhiều");

        assertThat(r.getStatus()).isEqualTo(ReviewStatus.CHANGES_REQUESTED);
        assertThat(votes).singleElement().satisfies(v -> {
            assertThat(v.getDecision()).isEqualTo(ReviewDecision.REQUEST_CHANGES);
            assertThat(v.getReason()).isEqualTo("Ngày 2 đi quá nhiều");
        });
        verify(notificationService).notify(eq(OWNER), eq(NotificationType.REVIEW), anyString(), anyString(), anyString());
        assertThatThrownBy(() -> service.approve(TRIP, 3L)).isInstanceOf(MemberRuleException.class).hasMessageContaining("kết thúc");
    }

    @Test
    void aMemberChangesTheirVoteInsteadOfAddingASecondOne() {
        openRound(NOW.minusHours(1));
        members(2L, 3L, 4L, 5L, 6L);
        service.approve(TRIP, 2L);
        service.approve(TRIP, 2L);
        assertThat(votes).hasSize(1);
    }

    @Test
    void approvingIsRefusedWhenNoRoundIsOpen() {
        when(reviewRepository.findFirstByTripIdOrderByVersionDesc(TRIP)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.approve(TRIP, 2L)).isInstanceOf(MemberRuleException.class);

        ItineraryReview r = openRound(NOW.minusHours(1));
        r.close(ReviewStatus.CONFIRMED, NOW.minusMinutes(5));
        assertThatThrownBy(() -> service.approve(TRIP, 2L)).isInstanceOf(MemberRuleException.class);
        assertThat(votes).isEmpty();
    }

    @Test
    void theOwnerDoesNotVote() {
        openRound(NOW.minusHours(1));
        assertThatThrownBy(() -> service.approve(TRIP, OWNER)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void after48HoursWithoutChangeRequestsTheRoundIsConfirmedWhenThePageOpens() {
        ItineraryReview r = openRound(NOW.minusHours(49));

        ReviewPage page = service.page(TRIP, OWNER);

        assertThat(r.getStatus()).isEqualTo(ReviewStatus.CONFIRMED);
        assertThat(page.round().status()).isEqualTo(ReviewStatus.CONFIRMED);
        assertThat(page.canSubmit()).isTrue();
        assertThat(page.voters()).isEqualTo(3);
    }

    @Test
    void thePageOfAMemberShowsTheirVoteAndTheCounts() {
        openRound(NOW.minusHours(2));
        service.approve(TRIP, 2L);

        ReviewPage page = service(NOW).page(TRIP, 2L);

        assertThat(page.canVote()).isTrue();
        assertThat(page.myDecision()).isEqualTo(ReviewDecision.APPROVE);
        assertThat(page.round().approvals()).isEqualTo(1);
        assertThat(page.answers()).hasSize(1);
    }
}
