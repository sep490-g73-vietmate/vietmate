package com.vietmate.member.service.impl;

import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.ReviewPage;
import com.vietmate.member.entity.ItineraryReview;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.ReviewDecision;
import com.vietmate.member.entity.ReviewStatus;
import com.vietmate.member.entity.ReviewVote;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.repository.ItineraryReviewRepository;
import com.vietmate.member.repository.ReviewVoteRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.ItineraryReviewService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * GBR-22: only the Trip Owner submits, and only when the itinerary has no Error-level issue. Every ACTIVE member except
 * the owner agrees or asks for changes within 48 hours. The itinerary is confirmed when more than half of those members
 * agree, or when 48 hours pass without a change request; a change request closes the round as CHANGES_REQUESTED and the
 * owner submits a new version. A new version replaces the open one (SUPERSEDED), so its votes no longer count.
 */
@Service
public class ItineraryReviewServiceImpl implements ItineraryReviewService {

    static final int MAX_REASON = 500;

    private final ItineraryReviewRepository reviewRepository;
    private final ReviewVoteRepository voteRepository;
    private final TripMemberRepository memberRepository;
    private final TripPermissionService permissionService;
    private final CurrentUserService currentUserService;
    private final ItineraryService itineraryService;
    private final FeasibilityService feasibilityService;
    private final NotificationService notificationService;
    private final Clock clock;

    public ItineraryReviewServiceImpl(ItineraryReviewRepository reviewRepository, ReviewVoteRepository voteRepository,
                                      TripMemberRepository memberRepository, TripPermissionService permissionService,
                                      CurrentUserService currentUserService, ItineraryService itineraryService,
                                      FeasibilityService feasibilityService, NotificationService notificationService,
                                      Optional<Clock> clock) {
        this.reviewRepository = reviewRepository;
        this.voteRepository = voteRepository;
        this.memberRepository = memberRepository;
        this.permissionService = permissionService;
        this.currentUserService = currentUserService;
        this.itineraryService = itineraryService;
        this.feasibilityService = feasibilityService;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional
    public ReviewPage page(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        TripBrief trip = itineraryService.brief(tripId);
        boolean owner = permissionService.isOwner(tripId, userId);
        List<Long> voters = voters(tripId, trip.ownerId());
        Optional<ItineraryReview> latest = reviewRepository.findFirstByTripIdOrderByVersionDesc(tripId);
        latest.ifPresent(r -> closeIfOverdue(r, trip, voters));
        if (latest.isEmpty()) {
            return new ReviewPage(tripId, trip.title(), owner, voters.size(), null, List.of(), null, null);
        }
        ItineraryReview r = latest.get();
        List<ReviewVote> votes = voteRepository.findByReviewId(r.getId()).stream()
                .filter(v -> voters.contains(v.getVoterId())).toList();
        long approvals = votes.stream().filter(v -> v.getDecision() == ReviewDecision.APPROVE).count();
        ReviewPage.Round round = new ReviewPage.Round(r.getId(), r.getVersion(), r.getStatus(), r.getCreatedAt(),
                r.getDeadlineAt(), r.getClosedAt(), approvals, votes.size() - approvals);
        List<ReviewPage.Answer> answers = votes.stream()
                .sorted(Comparator.comparing(ReviewVote::getUpdatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(v -> new ReviewPage.Answer(v.getVoterId(), currentUserService.brief(v.getVoterId()).fullName(),
                        v.getDecision(), v.getReason(), v.getUpdatedAt()))
                .toList();
        ReviewVote mine = votes.stream().filter(v -> v.getVoterId().equals(userId)).findFirst().orElse(null);
        return new ReviewPage(tripId, trip.title(), owner, voters.size(), round, answers,
                mine == null ? null : mine.getDecision(), mine == null ? null : mine.getReason());
    }

    @Override
    @Transactional
    public void submit(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        TripBrief trip = itineraryService.brief(tripId);
        if (trip.status() == TripStatus.COMPLETED || trip.status() == TripStatus.ONGOING) {
            throw new MemberRuleException("Chuyến đi đã bắt đầu hoặc kết thúc nên không gửi duyệt nữa.");
        }
        List<Long> voters = voters(tripId, ownerId);
        if (voters.isEmpty()) {
            throw new MemberRuleException("Chuyến chưa có thành viên khác nên lịch trình không cần nhóm duyệt (GBR-22).");
        }
        if (feasibilityService.hasBlockingErrors(tripId)) {
            throw new MemberRuleException("Lịch trình còn lỗi mức Error, hãy sửa trước khi gửi duyệt (MSG70, GBR-04).");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int version = 1;
        Optional<ItineraryReview> latest = reviewRepository.findFirstByTripIdOrderByVersionDesc(tripId);
        if (latest.isPresent()) {
            version = latest.get().getVersion() + 1;
            for (ItineraryReview open : reviewRepository.findByTripIdAndStatus(tripId, ReviewStatus.OPEN)) {
                open.close(ReviewStatus.SUPERSEDED, now);
                reviewRepository.save(open);
            }
        }
        reviewRepository.save(new ItineraryReview(tripId, version, ownerId, now));
        for (Long v : voters) {
            notificationService.notify(v, NotificationType.REVIEW, "Duyệt lịch trình",
                    "Chủ chuyến gửi lịch trình \"" + trip.title() + "\" (phiên bản " + version + ") để cả nhóm duyệt trong 48 giờ.",
                    "/trips/" + tripId + "/review");
        }
    }

    @Override
    @Transactional
    public void approve(Long tripId, Long userId) {
        vote(tripId, userId, ReviewDecision.APPROVE, null);
    }

    @Override
    @Transactional
    public void requestChanges(Long tripId, Long userId, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new MemberRuleException("Hãy nhập lý do cần sửa (MSG02).");
        }
        if (text.length() > MAX_REASON) {
            throw new MemberRuleException("Lý do tối đa " + MAX_REASON + " ký tự (MSG03).");
        }
        vote(tripId, userId, ReviewDecision.REQUEST_CHANGES, text);
    }

    // ------------------------------------------------------------------ helpers

    private void vote(Long tripId, Long userId, ReviewDecision decision, String reason) {
        permissionService.requireMember(tripId, userId);
        TripBrief trip = itineraryService.brief(tripId);
        if (trip.ownerId().equals(userId)) {
            throw new MemberRuleException("Chủ chuyến không bỏ phiếu cho lịch trình của mình.");
        }
        List<Long> voters = voters(tripId, trip.ownerId());
        ItineraryReview r = reviewRepository.findFirstByTripIdOrderByVersionDesc(tripId)
                .orElseThrow(() -> new MemberRuleException("Chủ chuyến chưa gửi lịch trình để duyệt."));
        closeIfOverdue(r, trip, voters);
        if (!r.isOpen()) {
            throw new MemberRuleException("Lượt duyệt này đã kết thúc.");
        }
        ReviewVote v = voteRepository.findByReviewIdAndVoterId(r.getId(), userId).orElseGet(() -> new ReviewVote(r.getId(), userId));
        v.setDecision(decision);
        v.setReason(reason);
        voteRepository.save(v);
        LocalDateTime now = LocalDateTime.now(clock);
        if (decision == ReviewDecision.REQUEST_CHANGES) {
            r.close(ReviewStatus.CHANGES_REQUESTED, now);
            reviewRepository.save(r);
            notificationService.notify(trip.ownerId(), NotificationType.REVIEW, "Thành viên yêu cầu sửa lịch trình",
                    currentUserService.brief(userId).fullName() + ": " + reason, "/trips/" + tripId + "/review");
            return;
        }
        long approvals = voteRepository.findByReviewId(r.getId()).stream()
                .filter(x -> voters.contains(x.getVoterId()) && x.getDecision() == ReviewDecision.APPROVE).count();
        if (approvals * 2 > voters.size()) {
            confirm(r, trip, now);
        }
    }

    /** GBR-22: after 48 hours the round is confirmed when nobody asked for changes. */
    private void closeIfOverdue(ItineraryReview r, TripBrief trip, List<Long> voters) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (!r.isOpen() || now.isBefore(r.getDeadlineAt())) {
            return;
        }
        boolean changes = voteRepository.findByReviewId(r.getId()).stream()
                .anyMatch(v -> voters.contains(v.getVoterId()) && v.getDecision() == ReviewDecision.REQUEST_CHANGES);
        if (changes) {
            r.close(ReviewStatus.CHANGES_REQUESTED, now);
            reviewRepository.save(r);
        } else {
            confirm(r, trip, now);
        }
    }

    private void confirm(ItineraryReview r, TripBrief trip, LocalDateTime now) {
        r.close(ReviewStatus.CONFIRMED, now);
        reviewRepository.save(r);
        for (TripMember m : memberRepository.findByTripIdAndStatus(trip.id(), MemberStatus.ACTIVE)) {
            notificationService.notify(m.getUserId(), NotificationType.REVIEW, "Lịch trình đã được chốt",
                    "Nhóm đã thống nhất lịch trình \"" + trip.title() + "\" (phiên bản " + r.getVersion() + ").",
                    "/itineraries/" + trip.id());
        }
    }

    private List<Long> voters(Long tripId, Long ownerId) {
        return memberRepository.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE).stream()
                .map(TripMember::getUserId).filter(id -> !id.equals(ownerId)).toList();
    }
}
