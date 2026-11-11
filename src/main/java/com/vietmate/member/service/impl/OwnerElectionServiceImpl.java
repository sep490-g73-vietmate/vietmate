package com.vietmate.member.service.impl;

import com.vietmate.common.job.Batches;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.*;
import com.vietmate.member.repository.OwnerElectionRepository;
import com.vietmate.member.repository.OwnerElectionVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.OwnerElectionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * JOB-07 (see {@link OwnerElectionService}). Owner of the job: Tỉnh; module keeper: Bắc.
 * TODO(Bắc): the trip's owner_id is changed through TripRepository until the itinerary module offers a service for it.
 */
@Service
public class OwnerElectionServiceImpl implements OwnerElectionService {

    private static final Logger log = LoggerFactory.getLogger(OwnerElectionServiceImpl.class);
    static final long TIE_HOURS = 24;

    private final OwnerElectionRepository electionRepository;
    private final OwnerElectionVoteRepository voteRepository;
    private final TripMemberRepository memberRepository;
    private final TripRepository tripRepository;
    private final NotificationService notificationService;
    private final TransactionOperations tx;

    public OwnerElectionServiceImpl(OwnerElectionRepository electionRepository, OwnerElectionVoteRepository voteRepository,
                                    TripMemberRepository memberRepository, TripRepository tripRepository,
                                    NotificationService notificationService, TransactionOperations tx) {
        this.electionRepository = electionRepository;
        this.voteRepository = voteRepository;
        this.memberRepository = memberRepository;
        this.tripRepository = tripRepository;
        this.notificationService = notificationService;
        this.tx = tx;
    }

    @Override
    public int closeDue(LocalDateTime now) {
        // one election per batch: a failure rolls back only that election and keeps its former owner
        return Batches.run("JOB-07", electionRepository.findOpenIds(), 1, tx,
                batch -> batch.stream().mapToInt(id -> closeIfDue(id, now)).sum(), log).done();
    }

    /** @return 1 when the election was closed, 0 when it is not due yet or waits for the former owner's pick */
    int closeIfDue(Long electionId, LocalDateTime now) {
        OwnerElection e = electionRepository.findById(electionId).orElse(null);
        if (e == null || e.getStatus() != OwnerElectionStatus.OPEN) {
            return 0;
        }
        List<TripMember> others = memberRepository.findByTripIdAndStatus(e.getTripId(), MemberStatus.ACTIVE).stream()
                .filter(m -> !m.getUserId().equals(e.getOldOwnerId()))
                .sorted(Comparator.comparing(TripMember::getJoinedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(TripMember::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        Map<Long, TripMember> byMemberId = others.stream().collect(Collectors.toMap(TripMember::getId, Function.identity()));
        Set<Long> voters = others.stream().map(TripMember::getUserId).collect(Collectors.toSet());
        // only votes of ACTIVE members for ACTIVE members count (someone may have left since voting)
        List<OwnerElectionVote> votes = voteRepository.findByElectionId(e.getId()).stream()
                .filter(v -> voters.contains(v.getVoterId()) && byMemberId.containsKey(v.getCandidateTripMemberId()))
                .toList();

        boolean tieWindow = e.getTieDeadlineAt() != null;
        boolean deadlinePassed = !now.isBefore(e.getDeadlineAt());
        boolean everyoneVoted = !others.isEmpty() && votes.size() >= others.size();
        if (tieWindow ? now.isBefore(e.getTieDeadlineAt()) : !(deadlinePassed || everyoneVoted)) {
            return 0;   // not due yet, or the former owner still has time to pick on a tie
        }

        if (others.isEmpty()) {
            // GBR-11: with nobody else in the trip the owner cannot leave (only delete the trip)
            e.cancel(now);
            electionRepository.save(e);
            notificationService.notify(e.getOldOwnerId(), NotificationType.OWNER_ELECTION, "Không thể chuyển quyền trưởng nhóm",
                    "Chuyến đi không còn thành viên nào khác nên bạn vẫn là trưởng nhóm. Bạn có thể xóa chuyến nếu không đi nữa.",
                    "/itineraries/" + e.getTripId());
            return 1;
        }

        TripMember winner;
        OwnerElectionMethod method;
        if (votes.isEmpty()) {
            winner = others.get(0);   // nobody voted: the earliest-joined member
            method = OwnerElectionMethod.EARLIEST_MEMBER;
        } else {
            Map<Long, Long> counts = votes.stream()
                    .collect(Collectors.groupingBy(OwnerElectionVote::getCandidateTripMemberId, Collectors.counting()));
            long best = Collections.max(counts.values());
            List<TripMember> leaders = others.stream().filter(m -> counts.getOrDefault(m.getId(), 0L) == best).toList();
            if (leaders.size() == 1) {
                winner = leaders.get(0);
                method = OwnerElectionMethod.VOTE;
            } else if (!tieWindow) {
                // a tie: the former owner gets 24 hours to pick one of the leaders
                e.setTieDeadlineAt(now.plusHours(TIE_HOURS));
                electionRepository.save(e);
                String names = leaders.size() + " thành viên";
                notificationService.notify(e.getOldOwnerId(), NotificationType.OWNER_ELECTION, "Bình chọn trưởng nhóm bị hòa",
                        "Có " + names + " cùng nhiều phiếu nhất. Bạn có 24 giờ để chọn trưởng nhóm mới; quá hạn hệ thống chọn "
                                + "người tham gia chuyến sớm nhất.", "/trips/" + e.getTripId() + "/members");
                return 0;
            } else {
                winner = leaders.get(0);   // tie window passed: the earliest-joined of the tied members (list is sorted)
                method = OwnerElectionMethod.EARLIEST_MEMBER;
            }
        }
        transfer(e, winner, method, now, others);
        return 1;
    }

    /** New owner OWNER, former owner a LEFT member, the trip's owner_id, the election COMPLETED; everybody is told. */
    private void transfer(OwnerElection e, TripMember winner, OwnerElectionMethod method, LocalDateTime now, List<TripMember> others) {
        TripMember old = memberRepository.findByTripIdAndUserId(e.getTripId(), e.getOldOwnerId()).orElse(null);
        if (old != null) {
            old.setRole(TripRole.MEMBER);   // exactly one OWNER per trip (DR-05)
            old.setStatus(MemberStatus.LEFT);
            old.setLeftAt(now);
            memberRepository.save(old);
        }
        winner.setRole(TripRole.OWNER);
        memberRepository.save(winner);
        Trip trip = tripRepository.findById(e.getTripId()).orElseThrow(() -> new NoSuchElementException("Trip " + e.getTripId()));
        trip.setOwnerId(winner.getUserId());
        tripRepository.save(trip);
        e.complete(winner.getUserId(), method, now);
        electionRepository.save(e);
        log.info("JOB-07: trip {} has a new owner {} ({}), former owner {} left", e.getTripId(), winner.getUserId(), method, e.getOldOwnerId());

        String title = trip.getTitle();
        List<Long> everyone = new ArrayList<>(others.stream().map(TripMember::getUserId).toList());
        everyone.add(e.getOldOwnerId());
        notificationService.notifyAll(everyone, NotificationType.OWNER_ELECTION, "Chuyến đi có trưởng nhóm mới",
                "Chuyến \"" + title + "\" đã có trưởng nhóm mới sau bình chọn; trưởng nhóm cũ đã rời chuyến.",
                "/trips/" + e.getTripId() + "/members");
    }
}
