package com.vietmate.groupplan.service;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.PollForm;
import com.vietmate.groupplan.dto.PollViews;
import com.vietmate.groupplan.entity.Poll;
import com.vietmate.groupplan.entity.PollOption;
import com.vietmate.groupplan.entity.PollStatus;
import com.vietmate.groupplan.entity.PollVote;
import com.vietmate.groupplan.repository.PollRepository;
import com.vietmate.groupplan.repository.PollVoteRepository;
import com.vietmate.groupplan.service.impl.PollServiceImpl;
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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC071 – UC076 group polls (W10 3.14): DR-32 one vote per member, DR-33 ACTIVE members and two choices, GBR-02. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PollServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;     // An, Trip Owner
    private static final Long BINH = 2L;      // creator of the poll
    private static final Long CHI = 3L;       // another ACTIVE member
    private static final Long LEFT = 4L;      // left the trip (LEFT / REMOVED)
    private static final Long POLL = 50L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 11, 9, 30);

    @Mock PollRepository pollRepository;
    @Mock PollVoteRepository voteRepository;
    @Mock TripPermissionService permissionService;
    @Mock TripMemberService memberService;
    @Mock CurrentUserService currentUserService;
    @Mock ItineraryService itineraryService;
    @Mock NotificationService notificationService;

    private PollServiceImpl service;
    private final List<PollVote> votes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant(), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new PollServiceImpl(pollRepository, voteRepository, permissionService, memberService,
                currentUserService, itineraryService, notificationService, Optional.of(clock));

        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, LEFT);
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        when(itineraryService.brief(TRIP)).thenReturn(new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), null, false, 3));
        when(currentUserService.brief(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return new UserBrief(id, "u" + id, "Người " + id, "u" + id + "@vm.vn", null, false);
        });
        when(memberService.list(TRIP, BINH)).thenReturn(List.of(member(OWNER, TripRole.OWNER), member(BINH, TripRole.MEMBER),
                member(CHI, TripRole.MEMBER)));

        // poll_votes kept in a list, with the unique key (poll_id, user_id) of the table
        when(voteRepository.findByPollIdAndUserId(anyLong(), anyLong())).thenAnswer(inv -> votes.stream()
                .filter(v -> v.getPollId().equals(inv.getArgument(0)) && v.getUserId().equals(inv.getArgument(1))).findFirst());
        when(voteRepository.existsByPollId(anyLong())).thenAnswer(inv -> votes.stream().anyMatch(v -> v.getPollId().equals(inv.getArgument(0))));
        when(voteRepository.findByPollIdIn(any())).thenAnswer(inv -> List.copyOf(votes));
        when(voteRepository.save(any())).thenAnswer(inv -> {
            PollVote v = inv.getArgument(0);
            if (v.getId() == null) {
                boolean duplicate = votes.stream().anyMatch(o -> o.getPollId().equals(v.getPollId()) && o.getUserId().equals(v.getUserId()));
                assertThat(duplicate).as("uk_poll_votes_poll_user").isFalse();
                v.setId(900L + votes.size());
                votes.add(v);
            }
            return v;
        });
        when(pollRepository.save(any())).thenAnswer(inv -> {
            Poll p = inv.getArgument(0);
            if (p.getId() == null) p.setId(POLL);
            return p;
        });
    }

    private static MemberView member(Long id, TripRole role) {
        return new MemberView(id, "Người " + id, "u" + id, null, role, LocalDateTime.of(2026, 10, 1, 8, 0), null);
    }

    /** An OPEN poll of BINH with choices 501 "Lẩu", 502 "Nướng". */
    private Poll openPoll() {
        Poll p = new Poll(TRIP, BINH, "Tối nay ăn gì?");
        p.setId(POLL);
        p.setCreatedAt(NOW.minusHours(1));
        p.replaceOptions(List.of("Lẩu", "Nướng"));
        p.getOptions().get(0).setId(501L);
        p.getOptions().get(1).setId(502L);
        when(pollRepository.findForUpdate(POLL, TRIP)).thenReturn(Optional.of(p));
        when(pollRepository.findById(POLL)).thenReturn(Optional.of(p));
        when(pollRepository.findByTripIdOrderByCreatedAtDescIdDesc(TRIP)).thenReturn(List.of(p));
        return p;
    }

    private static PollForm form(String question, String... options) {
        return new PollForm(question, new ArrayList<>(Arrays.asList(options)));
    }

    // ------------------------------------------------------------------ UC072

    @Nested
    @DisplayName("UC072 create")
    class Create {

        @Test
        @DisplayName("valid poll is saved OPEN with its choices in order and the other members are told")
        void valid() {
            Long id = service.create(TRIP, BINH, form("  Tối nay ăn gì? ", " Lẩu ", "", "Nướng"));

            assertThat(id).isEqualTo(POLL);
            ArgumentCaptor<Poll> saved = ArgumentCaptor.forClass(Poll.class);
            verify(pollRepository).save(saved.capture());
            Poll p = saved.getValue();
            assertThat(p.getQuestion()).isEqualTo("Tối nay ăn gì?");
            assertThat(p.getStatus()).isEqualTo(PollStatus.OPEN);
            assertThat(p.getCreatorId()).isEqualTo(BINH);
            assertThat(p.getOptions()).extracting(PollOption::getOptionText).containsExactly("Lẩu", "Nướng");
            assertThat(p.getOptions()).extracting(PollOption::getDisplayOrder).containsExactly(1, 2);

            ArgumentCaptor<Collection<Long>> to = ArgumentCaptor.forClass(Collection.class);
            verify(notificationService).notifyAll(to.capture(), eq(NotificationType.POLL), anyString(), contains("Tối nay ăn gì?"),
                    eq("/trips/10/group/polls"));
            assertThat(to.getValue()).containsExactlyInAnyOrder(OWNER, CHI);
        }

        @Test
        @DisplayName("fewer than 2 choices is refused (DR-33)")
        void fewerThanTwoOptions() {
            assertThatThrownBy(() -> service.create(TRIP, BINH, form("Đi đâu?", "Hồ Xuân Hương", "  ")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.DR33_TWO_OPTIONS);
            verify(pollRepository, never()).save(any());
            verifyNoInteractions(notificationService);
        }

        @Test
        @DisplayName("a person who is not an ACTIVE member cannot create a poll")
        void notMember() {
            assertThatThrownBy(() -> service.create(TRIP, LEFT, form("Đi đâu?", "A", "B")))
                    .isInstanceOf(AccessDeniedException.class);
            verify(pollRepository, never()).save(any());
        }

        @Test
        @DisplayName("question is required (MSG02) and at most 300 characters (MSG03)")
        void questionRules() {
            assertThatThrownBy(() -> service.create(TRIP, BINH, form("   ", "A", "B")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG02_QUESTION_REQUIRED);
            assertThatThrownBy(() -> service.create(TRIP, BINH, form("x".repeat(301), "A", "B")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG03_QUESTION_TOO_LONG);
            assertThat(service.create(TRIP, BINH, form("x".repeat(300), "A", "B"))).isEqualTo(POLL);
        }

        @Test
        @DisplayName("choices longer than 200 characters or the same twice (ignoring case) are refused")
        void optionRules() {
            assertThatThrownBy(() -> service.create(TRIP, BINH, form("Q", "A", "y".repeat(201))))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG03_OPTION_TOO_LONG);
            assertThatThrownBy(() -> service.create(TRIP, BINH, form("Q", "Lẩu", " lẩu ")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.DR33_DUPLICATE_OPTIONS);
        }
    }

    // ------------------------------------------------------------------ UC076

    @Nested
    @DisplayName("UC076 vote")
    class Vote {

        @Test
        @DisplayName("first vote stores one poll_votes row")
        void firstVote() {
            openPoll();
            service.vote(TRIP, POLL, 501L, CHI);

            assertThat(votes).hasSize(1);
            assertThat(votes.get(0).getPollOptionId()).isEqualTo(501L);
            assertThat(votes.get(0).getUserId()).isEqualTo(CHI);
        }

        @Test
        @DisplayName("voting again changes the choice and still leaves one row; pressing twice adds nothing (DR-32)")
        void changeVote() {
            openPoll();
            service.vote(TRIP, POLL, 501L, CHI);
            service.vote(TRIP, POLL, 501L, CHI);
            assertThat(votes).hasSize(1);

            service.vote(TRIP, POLL, 502L, CHI);
            assertThat(votes).hasSize(1);
            assertThat(votes.get(0).getPollOptionId()).isEqualTo(502L);
        }

        @Test
        @DisplayName("a CLOSED poll takes no votes")
        void closedPoll() {
            openPoll().close(NOW);
            assertThatThrownBy(() -> service.vote(TRIP, POLL, 501L, CHI))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.DR33_CLOSED);
            assertThat(votes).isEmpty();
        }

        @Test
        @DisplayName("a choice of another poll (or no choice) is refused")
        void optionOfAnotherPoll() {
            openPoll();
            assertThatThrownBy(() -> service.vote(TRIP, POLL, 777L, CHI))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.DR33_WRONG_OPTION);
            assertThatThrownBy(() -> service.vote(TRIP, POLL, null, CHI))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.DR33_WRONG_OPTION);
            assertThat(votes).isEmpty();
        }

        @Test
        @DisplayName("a member who left cannot vote; a poll of another trip is not found")
        void leftMemberAndOtherTrip() {
            openPoll();
            assertThatThrownBy(() -> service.vote(TRIP, POLL, 501L, LEFT)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.vote(TRIP, 999L, 501L, CHI)).isInstanceOf(NotFoundException.class);
            assertThat(votes).isEmpty();
        }
    }

    // ------------------------------------------------------------------ UC073

    @Nested
    @DisplayName("UC073 update")
    class Update {

        @Test
        @DisplayName("a poll that already has votes cannot be edited")
        void hasVotes() {
            Poll p = openPoll();
            service.vote(TRIP, POLL, 501L, CHI);

            assertThatThrownBy(() -> service.update(TRIP, POLL, BINH, form("Câu mới", "A", "B")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.UC073_HAS_VOTES);
            assertThatThrownBy(() -> service.editForm(TRIP, POLL, BINH))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.UC073_HAS_VOTES);
            assertThat(p.getQuestion()).isEqualTo("Tối nay ăn gì?");
        }

        @Test
        @DisplayName("the creator edits a poll without votes; another member is refused (MSG07)")
        void creatorOnly() {
            Poll p = openPoll();
            assertThatThrownBy(() -> service.update(TRIP, POLL, CHI, form("Câu mới", "A", "B")))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG07_NOT_ALLOWED);

            service.update(TRIP, POLL, BINH, form("Trưa nay ăn gì?", "Phở", "Bún", "Cơm"));
            assertThat(p.getQuestion()).isEqualTo("Trưa nay ăn gì?");
            assertThat(p.getOptions()).extracting(PollOption::getOptionText).containsExactly("Phở", "Bún", "Cơm");
        }
    }

    // ------------------------------------------------------------------ UC074, UC075

    @Nested
    @DisplayName("UC074 close and UC075 delete")
    class CloseAndDelete {

        @Test
        @DisplayName("the creator closes the poll: CLOSED with closed_at")
        void creatorCloses() {
            Poll p = openPoll();
            service.close(TRIP, POLL, BINH);
            assertThat(p.getStatus()).isEqualTo(PollStatus.CLOSED);
            assertThat(p.getClosedAt()).isEqualTo(NOW);

            assertThatThrownBy(() -> service.close(TRIP, POLL, BINH))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.UC074_ALREADY_CLOSED);
        }

        @Test
        @DisplayName("the Trip Owner may close a poll of another member")
        void ownerCloses() {
            Poll p = openPoll();
            service.close(TRIP, POLL, OWNER);
            assertThat(p.getStatus()).isEqualTo(PollStatus.CLOSED);
        }

        @Test
        @DisplayName("another member cannot close (MSG07)")
        void otherMemberCannotClose() {
            Poll p = openPoll();
            assertThatThrownBy(() -> service.close(TRIP, POLL, CHI))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG07_NOT_ALLOWED);
            assertThat(p.getStatus()).isEqualTo(PollStatus.OPEN);
        }

        @Test
        @DisplayName("the creator deletes the poll")
        void creatorDeletes() {
            Poll p = openPoll();
            service.delete(TRIP, POLL, BINH);
            verify(pollRepository).delete(p);
        }

        @Test
        @DisplayName("another member cannot delete (MSG07); a member who left gets 403")
        void otherMemberCannotDelete() {
            openPoll();
            assertThatThrownBy(() -> service.delete(TRIP, POLL, CHI))
                    .isInstanceOf(PollRuleException.class).hasMessage(PollServiceImpl.MSG07_NOT_ALLOWED);
            assertThatThrownBy(() -> service.delete(TRIP, POLL, LEFT)).isInstanceOf(AccessDeniedException.class);
            verify(pollRepository, never()).delete(any());
        }
    }

    // ------------------------------------------------------------------ UC071

    @Nested
    @DisplayName("UC071 view")
    class View {

        @Test
        @DisplayName("each choice shows its votes, percent and the viewer's choice")
        void results() {
            openPoll();
            service.vote(TRIP, POLL, 501L, OWNER);
            service.vote(TRIP, POLL, 501L, BINH);
            service.vote(TRIP, POLL, 502L, CHI);

            PollViews.Page page = service.page(TRIP, CHI);

            assertThat(page.tripTitle()).isEqualTo("Đà Lạt");
            PollViews.Item item = page.polls().get(0);
            assertThat(item.totalVotes()).isEqualTo(3);
            assertThat(item.myOptionId()).isEqualTo(502L);
            assertThat(item.creatorName()).isEqualTo("Người 2");
            assertThat(item.options()).extracting(PollViews.Choice::votes).containsExactly(2L, 1L);
            assertThat(item.options()).extracting(PollViews.Choice::percent).containsExactly(67, 33);
            assertThat(item.options()).extracting(PollViews.Choice::mine).containsExactly(false, true);
            assertThat(item.options()).extracting(PollViews.Choice::leading).containsExactly(true, false);
            assertThat(item.canManage()).isFalse();
            assertThat(item.canEdit()).isFalse();
        }

        @Test
        @DisplayName("the creator may edit while nobody voted; the owner may manage; a member who left cannot view")
        void permissions() {
            openPoll();
            PollViews.Item mine = service.page(TRIP, BINH).polls().get(0);
            assertThat(mine.canManage()).isTrue();
            assertThat(mine.canEdit()).isTrue();
            assertThat(mine.options()).extracting(PollViews.Choice::percent).containsExactly(0, 0);

            assertThat(service.page(TRIP, OWNER).polls().get(0).canManage()).isTrue();
            assertThatThrownBy(() -> service.page(TRIP, LEFT)).isInstanceOf(AccessDeniedException.class);
        }
    }
}
