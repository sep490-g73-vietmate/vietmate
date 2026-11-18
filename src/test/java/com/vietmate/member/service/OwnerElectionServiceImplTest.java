package com.vietmate.member.service;

import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.ElectionView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.OwnerElection;
import com.vietmate.member.entity.OwnerElectionVote;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.OwnerElectionRepository;
import com.vietmate.member.repository.OwnerElectionVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.impl.OwnerElectionServiceImpl;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** UC065, UC066, JOB-07: the new-owner vote of BR-11. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OwnerElectionServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;
    private static final Long BINH = 2L;
    private static final Long CHI = 3L;
    private static final Long DUNG = 4L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 20, 10, 0);

    @Mock OwnerElectionRepository elections;
    @Mock OwnerElectionVoteRepository votes;
    @Mock TripMemberRepository members;
    @Mock TripPermissionService permissions;
    @Mock CurrentUserService users;
    @Mock ItineraryService itineraries;
    @Mock NotificationService notifications;

    private final List<OwnerElectionVote> savedVotes = new ArrayList<>();
    private TripMember owner;
    private TripMember binh;
    private TripMember chi;
    private TripMember dung;
    private OwnerElectionServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new OwnerElectionServiceImpl(elections, votes, members, permissions, users, itineraries, notifications,
                Optional.of(clock));
        owner = member(101L, OWNER, TripRole.OWNER, 1);
        binh = member(102L, BINH, TripRole.MEMBER, 2);
        chi = member(103L, CHI, TripRole.MEMBER, 3);
        dung = member(104L, DUNG, TripRole.MEMBER, 4);
        when(members.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenAnswer(i -> active(owner, binh, chi, dung));
        when(members.findByTripIdAndUserId(eq(TRIP), anyLong())).thenAnswer(i -> {
            Long uid = i.getArgument(1);
            return List.of(owner, binh, chi, dung).stream().filter(m -> m.getUserId().equals(uid)).findFirst();
        });
        for (TripMember m : List.of(owner, binh, chi, dung)) {
            when(members.findById(m.getId())).thenReturn(Optional.of(m));
            when(users.brief(m.getUserId())).thenReturn(new UserBrief(m.getUserId(), "u" + m.getUserId(), "User " + m.getUserId(), null, null, true));
        }
        when(itineraries.brief(TRIP)).thenReturn(new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt", LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 3), TripStatus.UPCOMING, false, 4));
        when(elections.save(any())).thenAnswer(i -> i.getArgument(0));
        when(votes.save(any())).thenAnswer(i -> {
            OwnerElectionVote v = i.getArgument(0);
            if (!savedVotes.contains(v)) {
                savedVotes.add(v);
            }
            return v;
        });
        when(votes.findByElectionId(any())).thenAnswer(i -> List.copyOf(savedVotes));
        when(votes.findByElectionIdAndVoterId(any(), anyLong())).thenAnswer(i -> {
            Long voter = i.getArgument(1);
            return savedVotes.stream().filter(v -> v.getVoterId().equals(voter)).findFirst();
        });
    }

    @Test
    void theOwnerOpensA48HourVoteAndTheOtherMembersAreTold() {
        when(elections.save(any())).thenAnswer(i -> { OwnerElection e = i.getArgument(0); ReflectionTestUtils.setField(e, "id", 7L); return e; });

        Long id = service.start(TRIP, OWNER);

        assertThat(id).isEqualTo(7L);
        verify(elections).save(argThat(e -> e.getDeadlineAt().equals(NOW.plusHours(48)) && e.getOldOwnerId().equals(OWNER)));
        verify(notifications, times(3)).notify(anyLong(), eq(NotificationType.OWNER_ELECTION), anyString(), anyString(), anyString());
        verify(notifications, never()).notify(eq(OWNER), any(), anyString(), anyString(), anyString());
    }

    @Test
    void anOwnerWithoutOtherMembersCannotLeaveAndASecondVoteIsRefused() {
        when(members.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenReturn(List.of(owner));
        assertThatThrownBy(() -> service.start(TRIP, OWNER)).isInstanceOf(MemberRuleException.class).hasMessageContaining("xóa chuyến");

        when(members.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenAnswer(i -> active(owner, binh, chi, dung));
        open();
        assertThatThrownBy(() -> service.start(TRIP, OWNER)).isInstanceOf(MemberRuleException.class).hasMessageContaining("đang diễn ra");
        verify(elections, never()).save(any());
    }

    @Test
    void onlyTheOwnerStartsTheVote() {
        doThrow(new AccessDeniedException("owner only")).when(permissions).requireOwner(TRIP, BINH);
        assertThatThrownBy(() -> service.start(TRIP, BINH)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aMemberVotesOnceAndMayChangeTheVote() {
        OwnerElection e = open();

        service.vote(TRIP, BINH, CHI);
        service.vote(TRIP, BINH, DUNG);

        assertThat(savedVotes).hasSize(1);
        assertThat(savedVotes.get(0).getCandidateTripMemberId()).isEqualTo(dung.getId());
        assertThat(e.getStatus()).isEqualTo(OwnerElection.Status.OPEN);
    }

    @Test
    void theLeavingOwnerDoesNotVoteAndCannotBeChosen() {
        open();
        assertThatThrownBy(() -> service.vote(TRIP, OWNER, BINH)).isInstanceOf(MemberRuleException.class);
        assertThatThrownBy(() -> service.vote(TRIP, BINH, OWNER)).isInstanceOf(MemberRuleException.class);
        assertThat(savedVotes).isEmpty();
    }

    @Test
    void whenEverybodyHasVotedTheMemberWithMostVotesBecomesOwnerAndTheOldOwnerLeaves() {
        OwnerElection e = open();

        service.vote(TRIP, BINH, CHI);
        service.vote(TRIP, CHI, CHI);
        service.vote(TRIP, DUNG, BINH);

        assertThat(e.getStatus()).isEqualTo(OwnerElection.Status.COMPLETED);
        assertThat(e.getMethod()).isEqualTo(OwnerElection.Method.VOTE);
        assertThat(e.getNewOwnerId()).isEqualTo(CHI);
        assertThat(chi.getRole()).isEqualTo(TripRole.OWNER);
        assertThat(owner.getRole()).isEqualTo(TripRole.MEMBER);
        assertThat(owner.getStatus()).isEqualTo(MemberStatus.LEFT);
        verify(itineraries).changeOwner(TRIP, CHI);
        verify(notifications).notify(eq(OWNER), eq(NotificationType.OWNER_ELECTION), anyString(), anyString(), eq("/itineraries"));
    }

    @Test
    void aTieWaitsForTheOldOwnerWhoPicksOneOfTheTiedMembers() {
        dung.setStatus(MemberStatus.LEFT);
        OwnerElection e = open();

        service.vote(TRIP, BINH, CHI);
        service.vote(TRIP, CHI, BINH);

        assertThat(e.isWaitingForTiePick()).isTrue();
        assertThat(e.getTieDeadlineAt()).isEqualTo(NOW.plusHours(24));
        assertThatThrownBy(() -> service.vote(TRIP, BINH, BINH)).isInstanceOf(MemberRuleException.class);

        service.pickOnTie(TRIP, OWNER, BINH);

        assertThat(e.getMethod()).isEqualTo(OwnerElection.Method.TIE_PICK);
        assertThat(e.getNewOwnerId()).isEqualTo(BINH);
        verify(itineraries).changeOwner(TRIP, BINH);
    }

    @Test
    void theJobPicksTheEarliestMemberWhenNobodyVotedOrTheTiePickExpired() {
        OwnerElection e = open();
        ReflectionTestUtils.setField(e, "deadlineAt", NOW.minusMinutes(1));
        when(elections.findByStatus(OwnerElection.Status.OPEN)).thenReturn(List.of(e));

        assertThat(service.closeDue()).isEqualTo(1);
        assertThat(e.getNewOwnerId()).isEqualTo(BINH);
        assertThat(e.getMethod()).isEqualTo(OwnerElection.Method.EARLIEST_MEMBER);

        OwnerElection tie = open();
        tie.setTieDeadlineAt(NOW.minusMinutes(1));
        savedVotes.add(new OwnerElectionVote(null, BINH, dung.getId()));
        savedVotes.add(new OwnerElectionVote(null, DUNG, chi.getId()));
        binh.setRole(TripRole.MEMBER);
        when(elections.findByStatus(OwnerElection.Status.OPEN)).thenReturn(List.of(tie));

        service.closeDue();

        assertThat(tie.getNewOwnerId()).isEqualTo(CHI);
        assertThat(tie.getMethod()).isEqualTo(OwnerElection.Method.EARLIEST_MEMBER);
    }

    @Test
    void theJobLeavesVotesThatAreStillRunning() {
        OwnerElection e = open();
        when(elections.findByStatus(OwnerElection.Status.OPEN)).thenReturn(List.of(e));

        assertThat(service.closeDue()).isZero();
        assertThat(e.getStatus()).isEqualTo(OwnerElection.Status.OPEN);
        verify(itineraries, never()).changeOwner(any(), any());
    }

    @Test
    void theOwnerCanStayAndCancelTheVote() {
        OwnerElection e = open();

        service.cancel(TRIP, OWNER);

        assertThat(e.getStatus()).isEqualTo(OwnerElection.Status.CANCELLED);
        assertThatThrownBy(() -> service.cancel(TRIP, BINH)).isInstanceOf(Exception.class);
    }

    @Test
    void theMembersPageShowsCandidatesVotesAndWhoMayVote() {
        open();
        service.vote(TRIP, BINH, CHI);

        ElectionView forBinh = service.current(TRIP, BINH).orElseThrow();
        assertThat(forBinh.candidates()).extracting(ElectionView.Candidate::userId).containsExactly(BINH, CHI, DUNG);
        assertThat(forBinh.myChoice()).isEqualTo(CHI);
        assertThat(forBinh.canVote()).isTrue();
        assertThat(forBinh.votes()).isEqualTo(1);
        assertThat(forBinh.voters()).isEqualTo(3);

        ElectionView forOwner = service.current(TRIP, OWNER).orElseThrow();
        assertThat(forOwner.canVote()).isFalse();
        assertThat(forOwner.isOldOwner()).isTrue();
    }

    private OwnerElection open() {
        OwnerElection e = new OwnerElection(TRIP, OWNER, NOW);
        ReflectionTestUtils.setField(e, "id", 7L);
        when(elections.findFirstByTripIdAndStatus(TRIP, OwnerElection.Status.OPEN))
                .thenAnswer(i -> e.getStatus() == OwnerElection.Status.OPEN ? Optional.of(e) : Optional.empty());
        return e;
    }

    private static List<TripMember> active(TripMember... all) {
        return List.of(all).stream().filter(m -> m.getStatus() == MemberStatus.ACTIVE).toList();
    }

    private static TripMember member(Long id, Long userId, TripRole role, int joinedDay) {
        TripMember m = new TripMember(TRIP, userId, role);
        ReflectionTestUtils.setField(m, "id", id);
        ReflectionTestUtils.setField(m, "joinedAt", LocalDateTime.of(2026, 11, joinedDay, 9, 0));
        return m;
    }
}
