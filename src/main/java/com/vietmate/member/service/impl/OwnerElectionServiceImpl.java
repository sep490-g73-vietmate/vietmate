package com.vietmate.member.service.impl;

import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.ElectionView;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.OwnerElection;
import com.vietmate.member.entity.OwnerElectionVote;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.OwnerElectionRepository;
import com.vietmate.member.repository.OwnerElectionVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.OwnerElectionService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * BR-11: when the Trip Owner wants to leave, the other ACTIVE members vote for 48 hours; the member with the most votes
 * becomes the owner. On a tie the former owner picks among the tied members within 24 hours, after that the
 * earliest-joined of them is chosen; when nobody voted the earliest-joined member is chosen. The former owner then
 * leaves the trip. When everybody has voted the result is applied at once.
 */
@Service
public class OwnerElectionServiceImpl implements OwnerElectionService {

    private final OwnerElectionRepository elections;
    private final OwnerElectionVoteRepository votes;
    private final TripMemberRepository members;
    private final TripPermissionService permissions;
    private final CurrentUserService users;
    private final ItineraryService itineraries;
    private final NotificationService notifications;
    private final Clock clock;

    public OwnerElectionServiceImpl(OwnerElectionRepository elections, OwnerElectionVoteRepository votes,
                                    TripMemberRepository members, TripPermissionService permissions,
                                    CurrentUserService users, ItineraryService itineraries,
                                    NotificationService notifications, Optional<Clock> clock) {
        this.elections = elections;
        this.votes = votes;
        this.members = members;
        this.permissions = permissions;
        this.users = users;
        this.itineraries = itineraries;
        this.notifications = notifications;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional
    public Long start(Long tripId, Long ownerId) {
        permissions.requireOwner(tripId, ownerId);
        TripBrief trip = itineraries.brief(tripId);
        if (trip.status() == TripStatus.COMPLETED) {
            throw new MemberRuleException("Chuyến đi đã kết thúc.");
        }
        if (elections.findFirstByTripIdAndStatus(tripId, OwnerElection.Status.OPEN).isPresent()) {
            throw new MemberRuleException("Cuộc bầu chủ chuyến mới đang diễn ra.");
        }
        List<TripMember> candidates = candidates(tripId, ownerId);
        if (candidates.isEmpty()) {
            throw new MemberRuleException("Chuyến không còn thành viên nào khác nên bạn chưa rời được; bạn chỉ có thể xóa chuyến (BR-11).");
        }
        OwnerElection election = elections.save(new OwnerElection(tripId, ownerId, now()));
        String owner = users.brief(ownerId).fullName();
        for (TripMember m : candidates) {
            notifications.notify(m.getUserId(), NotificationType.OWNER_ELECTION, "Bầu chủ chuyến mới",
                    owner + " muốn rời chuyến \"" + trip.title() + "\". Hãy bầu chủ chuyến mới trong 48 giờ.", membersLink(tripId));
        }
        return election.getId();
    }

    @Override
    @Transactional
    public void cancel(Long tripId, Long ownerId) {
        OwnerElection election = open(tripId);
        if (!election.getOldOwnerId().equals(ownerId)) {
            throw new AccessDeniedException("Only the owner who started the vote can cancel it");
        }
        election.cancel(now());
        elections.save(election);
        String title = itineraries.brief(tripId).title();
        for (TripMember m : candidates(tripId, ownerId)) {
            notifications.notify(m.getUserId(), NotificationType.OWNER_ELECTION, "Hủy bầu chủ chuyến",
                    "Chủ chuyến ở lại chuyến \"" + title + "\", cuộc bầu chủ chuyến mới đã hủy.", membersLink(tripId));
        }
    }

    @Override
    @Transactional
    public void vote(Long tripId, Long userId, Long candidateUserId) {
        permissions.requireMember(tripId, userId);
        OwnerElection election = open(tripId);
        if (election.getOldOwnerId().equals(userId)) {
            throw new MemberRuleException("Chủ chuyến đang rời chuyến không bỏ phiếu; khi hòa phiếu bạn sẽ chọn trong 24 giờ.");
        }
        if (election.isWaitingForTiePick()) {
            throw new MemberRuleException("Thời gian bỏ phiếu đã hết, đang chờ chủ chuyến chọn giữa các thành viên hòa phiếu.");
        }
        TripMember candidate = candidates(tripId, election.getOldOwnerId()).stream()
                .filter(m -> m.getUserId().equals(candidateUserId)).findFirst()
                .orElseThrow(() -> new MemberRuleException("Chỉ bầu được thành viên đang ở trong chuyến (không phải chủ chuyến đang rời)."));
        OwnerElectionVote vote = votes.findByElectionIdAndVoterId(election.getId(), userId)
                .orElseGet(() -> new OwnerElectionVote(election.getId(), userId, candidate.getId()));
        vote.setCandidateTripMemberId(candidate.getId());
        votes.save(vote);
        if (allVoted(election)) {
            resolve(election, now());
        }
    }

    @Override
    @Transactional
    public void pickOnTie(Long tripId, Long ownerId, Long candidateUserId) {
        OwnerElection election = open(tripId);
        if (!election.getOldOwnerId().equals(ownerId)) {
            throw new AccessDeniedException("Only the former owner picks on a tie");
        }
        LocalDateTime now = now();
        if (!election.isWaitingForTiePick() || now.isAfter(election.getTieDeadlineAt())) {
            throw new MemberRuleException("Hiện không có lượt hòa phiếu nào chờ bạn chọn.");
        }
        TripMember chosen = tied(election).stream().filter(m -> m.getUserId().equals(candidateUserId)).findFirst()
                .orElseThrow(() -> new MemberRuleException("Chỉ chọn được một trong các thành viên hòa phiếu."));
        complete(election, chosen, OwnerElection.Method.TIE_PICK, now);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ElectionView> current(Long tripId, Long userId) {
        permissions.requireMember(tripId, userId);
        return elections.findFirstByTripIdAndStatus(tripId, OwnerElection.Status.OPEN).map(e -> {
            List<TripMember> candidates = candidates(tripId, e.getOldOwnerId());
            Map<Long, Long> count = count(e);
            List<ElectionView.Candidate> rows = candidates.stream()
                    .sorted(Comparator.comparing(TripMember::getJoinedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(m -> {
                        var u = users.brief(m.getUserId());
                        return new ElectionView.Candidate(u.id(), u.fullName(), u.username(), count.getOrDefault(m.getId(), 0L));
                    }).toList();
            Long myChoice = votes.findByElectionIdAndVoterId(e.getId(), userId)
                    .flatMap(v -> members.findById(v.getCandidateTripMemberId()))
                    .map(TripMember::getUserId).orElse(null);
            boolean oldOwner = e.getOldOwnerId().equals(userId);
            List<Long> tied = e.isWaitingForTiePick() ? tied(e).stream().map(TripMember::getUserId).toList() : List.of();
            int cast = (int) votes.findByElectionId(e.getId()).stream().filter(v -> isCandidate(v, candidates)).count();
            return new ElectionView(e.getId(), users.brief(e.getOldOwnerId()).fullName(), e.getDeadlineAt(), e.getTieDeadlineAt(),
                    e.isWaitingForTiePick(), rows, tied, myChoice, cast, candidates.size(),
                    !oldOwner && !e.isWaitingForTiePick(), oldOwner);
        });
    }

    @Override
    @Transactional
    public int closeDue() {
        LocalDateTime now = now();
        int closed = 0;
        for (OwnerElection e : elections.findByStatus(OwnerElection.Status.OPEN)) {
            boolean due = e.isWaitingForTiePick() ? !now.isBefore(e.getTieDeadlineAt()) : !now.isBefore(e.getDeadlineAt()) || allVoted(e);
            if (due) {
                resolve(e, now);
                if (e.getStatus() != OwnerElection.Status.OPEN) {
                    closed++;
                }
            }
        }
        return closed;
    }

    // ------------------------------------------------------------------ result (BR-11)

    private void resolve(OwnerElection e, LocalDateTime now) {
        List<TripMember> candidates = candidates(e.getTripId(), e.getOldOwnerId());
        if (candidates.isEmpty()) {
            e.cancel(now);
            elections.save(e);
            notifications.notify(e.getOldOwnerId(), NotificationType.OWNER_ELECTION, "Cuộc bầu chủ chuyến đã dừng",
                    "Chuyến không còn thành viên nào khác nên bạn vẫn là chủ chuyến.", membersLink(e.getTripId()));
            return;
        }
        if (e.isWaitingForTiePick()) {
            List<TripMember> tied = tied(e);
            complete(e, earliest(tied.isEmpty() ? candidates : tied), OwnerElection.Method.EARLIEST_MEMBER, now);
            return;
        }
        Map<Long, Long> count = count(e);
        long max = candidates.stream().mapToLong(m -> count.getOrDefault(m.getId(), 0L)).max().orElse(0);
        if (max == 0) {
            complete(e, earliest(candidates), OwnerElection.Method.EARLIEST_MEMBER, now);
            return;
        }
        List<TripMember> top = candidates.stream().filter(m -> count.getOrDefault(m.getId(), 0L) == max).toList();
        if (top.size() == 1) {
            complete(e, top.get(0), OwnerElection.Method.VOTE, now);
            return;
        }
        e.setTieDeadlineAt(now.plusHours(OwnerElection.TIE_PICK_HOURS));
        elections.save(e);
        notifications.notify(e.getOldOwnerId(), NotificationType.OWNER_ELECTION, "Hòa phiếu bầu chủ chuyến",
                "Có " + top.size() + " thành viên bằng phiếu. Hãy chọn chủ chuyến mới trong 24 giờ, nếu không người tham gia sớm nhất sẽ được chọn.",
                membersLink(e.getTripId()));
    }

    private void complete(OwnerElection e, TripMember winner, OwnerElection.Method method, LocalDateTime now) {
        TripMember old = members.findByTripIdAndUserId(e.getTripId(), e.getOldOwnerId()).orElseThrow();
        old.setRole(TripRole.MEMBER);
        old.setStatus(MemberStatus.LEFT);
        old.setLeftAt(now);
        members.save(old);
        winner.setRole(TripRole.OWNER);
        members.save(winner);
        itineraries.changeOwner(e.getTripId(), winner.getUserId());
        e.complete(winner.getUserId(), method, now);
        elections.save(e);

        String title = itineraries.brief(e.getTripId()).title();
        String name = users.brief(winner.getUserId()).fullName();
        for (TripMember m : members.findByTripIdAndStatus(e.getTripId(), MemberStatus.ACTIVE)) {
            notifications.notify(m.getUserId(), NotificationType.OWNER_ELECTION, "Chủ chuyến mới",
                    name + " là chủ chuyến mới của \"" + title + "\".", membersLink(e.getTripId()));
        }
        notifications.notify(e.getOldOwnerId(), NotificationType.OWNER_ELECTION, "Bạn đã rời chuyến",
                name + " là chủ chuyến mới của \"" + title + "\"; bạn đã rời chuyến.", "/itineraries");
    }

    // ------------------------------------------------------------------ helpers

    private OwnerElection open(Long tripId) {
        return elections.findFirstByTripIdAndStatus(tripId, OwnerElection.Status.OPEN)
                .orElseThrow(() -> new MemberRuleException("Chuyến đi không có cuộc bầu chủ chuyến nào đang diễn ra."));
    }

    /** ACTIVE members other than the owner who wants to leave: they vote and can be chosen. */
    private List<TripMember> candidates(Long tripId, Long oldOwnerId) {
        return members.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE).stream()
                .filter(m -> !m.getUserId().equals(oldOwnerId)).toList();
    }

    /** Votes per candidate (trip_members.id); votes for members who left no longer count. */
    private Map<Long, Long> count(OwnerElection e) {
        Map<Long, Long> count = new HashMap<>();
        List<TripMember> candidates = candidates(e.getTripId(), e.getOldOwnerId());
        for (OwnerElectionVote v : votes.findByElectionId(e.getId())) {
            if (isCandidate(v, candidates)) {
                count.merge(v.getCandidateTripMemberId(), 1L, Long::sum);
            }
        }
        return count;
    }

    private List<TripMember> tied(OwnerElection e) {
        List<TripMember> candidates = candidates(e.getTripId(), e.getOldOwnerId());
        Map<Long, Long> count = count(e);
        long max = candidates.stream().mapToLong(m -> count.getOrDefault(m.getId(), 0L)).max().orElse(0);
        return max == 0 ? List.of() : candidates.stream().filter(m -> count.getOrDefault(m.getId(), 0L) == max).toList();
    }

    private boolean allVoted(OwnerElection e) {
        List<TripMember> candidates = candidates(e.getTripId(), e.getOldOwnerId());
        long voted = votes.findByElectionId(e.getId()).stream()
                .filter(v -> isCandidate(v, candidates))
                .filter(v -> candidates.stream().anyMatch(m -> m.getUserId().equals(v.getVoterId())))
                .count();
        return !candidates.isEmpty() && voted >= candidates.size();
    }

    private static boolean isCandidate(OwnerElectionVote v, List<TripMember> candidates) {
        return candidates.stream().anyMatch(m -> m.getId() != null && m.getId().equals(v.getCandidateTripMemberId()));
    }

    private static TripMember earliest(List<TripMember> list) {
        return list.stream().min(Comparator.comparing(TripMember::getJoinedAt, Comparator.nullsLast(Comparator.naturalOrder()))).orElseThrow();
    }

    private static String membersLink(Long tripId) {
        return "/trips/" + tripId + "/members";
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
