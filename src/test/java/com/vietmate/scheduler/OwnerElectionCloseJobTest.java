package com.vietmate.scheduler;

import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.*;
import com.vietmate.member.repository.OwnerElectionRepository;
import com.vietmate.member.repository.OwnerElectionVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.OwnerElectionService;
import com.vietmate.member.service.impl.OwnerElectionServiceImpl;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** JOB-07 (UC066, GBR-11): OwnerElectionCloseJob and OwnerElectionService.closeDue(now). */
class OwnerElectionCloseJobTest {

    private static final Long TRIP = 10L;
    private static final Long OLD = 1L;          // owner who leaves
    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 10, 9, 0);
    private static final LocalDateTime AFTER_48H = START.plusHours(49);

    private OwnerElectionRepository electionRepository;
    private OwnerElectionVoteRepository voteRepository;
    private TripMemberRepository memberRepository;
    private NotificationService notificationService;
    private OwnerElectionServiceImpl service;
    private Trip trip;
    private TripMember owner, an, binh, chi;   // an joined first, then binh, then chi
    private final List<OwnerElectionVote> votes = new ArrayList<>();
    private final Map<Long, OwnerElection> elections = new HashMap<>();

    @BeforeEach
    void setUp() {
        electionRepository = mock(OwnerElectionRepository.class);
        voteRepository = mock(OwnerElectionVoteRepository.class);
        memberRepository = mock(TripMemberRepository.class);
        TripRepository tripRepository = mock(TripRepository.class);
        notificationService = mock(NotificationService.class);
        service = new OwnerElectionServiceImpl(electionRepository, voteRepository, memberRepository, tripRepository,
                notificationService, TransactionOperations.withoutTransaction());
        trip = new Trip();
        trip.setId(TRIP);
        trip.setOwnerId(OLD);
        trip.setTitle("Đà Lạt");
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip));

        owner = member(100L, OLD, TripRole.OWNER, START.minusDays(30));
        an = member(101L, 2L, TripRole.MEMBER, START.minusDays(20));
        binh = member(102L, 3L, TripRole.MEMBER, START.minusDays(10));
        chi = member(103L, 4L, TripRole.MEMBER, START.minusDays(5));
        when(memberRepository.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenAnswer(inv -> List.of(owner, chi, binh, an));
        when(memberRepository.findByTripIdAndUserId(TRIP, OLD)).thenReturn(Optional.of(owner));
        when(voteRepository.findByElectionId(anyLong())).thenAnswer(inv -> List.copyOf(votes));
        when(electionRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(elections.get((Long) inv.getArgument(0))));
        when(electionRepository.findOpenIds()).thenAnswer(inv -> elections.values().stream()
                .filter(e -> e.getStatus() == OwnerElectionStatus.OPEN).map(OwnerElection::getId).sorted().toList());
    }

    private static TripMember member(Long id, Long userId, TripRole role, LocalDateTime joined) {
        TripMember m = new TripMember(TRIP, userId, role);
        ReflectionTestUtils.setField(m, "id", id);
        ReflectionTestUtils.setField(m, "joinedAt", joined);
        return m;
    }

    private OwnerElection election(long id) {
        OwnerElection e = new OwnerElection(TRIP, OLD, START);
        e.setId(id);
        elections.put(id, e);
        return e;
    }

    private void vote(Long voter, TripMember candidate) {
        votes.add(new OwnerElectionVote(1L, voter, candidate.getId()));
    }

    @Test
    @DisplayName("winner: most votes after 48 hours becomes OWNER, the trip changes owner, the former owner is LEFT, everybody told")
    void winner() {
        OwnerElection e = election(1L);
        vote(2L, chi);
        vote(3L, chi);
        vote(4L, binh);

        assertThat(service.closeDue(AFTER_48H)).isEqualTo(1);

        assertThat(e.getStatus()).isEqualTo(OwnerElectionStatus.COMPLETED);
        assertThat(e.getMethod()).isEqualTo(OwnerElectionMethod.VOTE);
        assertThat(e.getNewOwnerId()).isEqualTo(4L);
        assertThat(chi.getRole()).isEqualTo(TripRole.OWNER);
        assertThat(owner.getRole()).isEqualTo(TripRole.MEMBER);
        assertThat(owner.getStatus()).isEqualTo(MemberStatus.LEFT);
        assertThat(owner.getLeftAt()).isEqualTo(AFTER_48H);
        assertThat(trip.getOwnerId()).isEqualTo(4L);
        verify(notificationService).notifyAll(argThat(c -> c.containsAll(List.of(1L, 2L, 3L, 4L))),
                eq(NotificationType.OWNER_ELECTION), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("every member voted before 48 hours: closed at once")
    void allVotedEarly() {
        OwnerElection e = election(1L);
        vote(2L, binh);
        vote(3L, binh);
        vote(4L, an);
        assertThat(service.closeDue(START.plusHours(3))).isEqualTo(1);
        assertThat(e.getNewOwnerId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("not due: under 48 hours and not everybody voted, nothing changes")
    void notDue() {
        OwnerElection e = election(1L);
        vote(2L, binh);
        assertThat(service.closeDue(START.plusHours(47))).isZero();
        assertThat(e.getStatus()).isEqualTo(OwnerElectionStatus.OPEN);
        assertThat(owner.getRole()).isEqualTo(TripRole.OWNER);
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("tie: the former owner gets 24 hours to pick; after that the earliest-joined of the tied members wins")
    void tie() {
        OwnerElection e = election(1L);
        vote(2L, chi);
        vote(3L, binh);   // binh 1, chi 1: tie; an joined earliest but has no vote

        assertThat(service.closeDue(AFTER_48H)).isZero();
        assertThat(e.getStatus()).isEqualTo(OwnerElectionStatus.OPEN);
        assertThat(e.getTieDeadlineAt()).isEqualTo(AFTER_48H.plusHours(24));
        verify(notificationService).notify(eq(OLD), eq(NotificationType.OWNER_ELECTION), anyString(), contains("24 giờ"), anyString());

        assertThat(service.closeDue(AFTER_48H.plusHours(23))).isZero();   // still within the 24 hours

        assertThat(service.closeDue(AFTER_48H.plusHours(25))).isEqualTo(1);
        assertThat(e.getNewOwnerId()).isEqualTo(3L);                       // binh joined before chi
        assertThat(e.getMethod()).isEqualTo(OwnerElectionMethod.EARLIEST_MEMBER);
    }

    @Test
    @DisplayName("no votes: the earliest-joined member becomes owner")
    void noVotes() {
        OwnerElection e = election(1L);
        assertThat(service.closeDue(AFTER_48H)).isEqualTo(1);
        assertThat(e.getNewOwnerId()).isEqualTo(2L);
        assertThat(e.getMethod()).isEqualTo(OwnerElectionMethod.EARLIEST_MEMBER);
        assertThat(an.getRole()).isEqualTo(TripRole.OWNER);
    }

    @Test
    @DisplayName("nobody else in the trip: the owner cannot leave, the election is CANCELLED")
    void nobodyElse() {
        when(memberRepository.findByTripIdAndStatus(TRIP, MemberStatus.ACTIVE)).thenAnswer(inv -> List.of(owner));
        OwnerElection e = election(1L);
        assertThat(service.closeDue(AFTER_48H)).isEqualTo(1);
        assertThat(e.getStatus()).isEqualTo(OwnerElectionStatus.CANCELLED);
        assertThat(owner.getRole()).isEqualTo(TripRole.OWNER);
        assertThat(owner.getStatus()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    @DisplayName("one election failing is rolled back alone (former owner kept); the next one is closed")
    void oneBatchFails() {
        election(1L);
        OwnerElection second = new OwnerElection(20L, 9L, START);
        second.setId(2L);
        elections.put(2L, second);
        TripMember lone = member(200L, 9L, TripRole.OWNER, START.minusDays(1));
        when(memberRepository.findByTripIdAndStatus(20L, MemberStatus.ACTIVE)).thenReturn(List.of(lone));
        when(voteRepository.findByElectionId(1L)).thenThrow(new IllegalStateException("deadlock"));

        assertThat(service.closeDue(AFTER_48H)).isEqualTo(1);
        assertThat(elections.get(1L).getStatus()).isEqualTo(OwnerElectionStatus.OPEN);
        assertThat(owner.getRole()).isEqualTo(TripRole.OWNER);
        assertThat(second.getStatus()).isEqualTo(OwnerElectionStatus.CANCELLED);
    }

    @Test
    @DisplayName("the job passes its time and logs a failure instead of throwing")
    void job() {
        OwnerElectionService s = mock(OwnerElectionService.class);
        when(s.closeDue(AFTER_48H)).thenReturn(2);
        assertThat(new OwnerElectionCloseJob(s).run(AFTER_48H)).isEqualTo(2);
        when(s.closeDue(AFTER_48H)).thenThrow(new IllegalStateException("db down"));
        assertThat(new OwnerElectionCloseJob(s).run(AFTER_48H)).isZero();
    }
}
