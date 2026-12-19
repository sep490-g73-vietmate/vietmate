package com.vietmate.history.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.history.dto.*;
import com.vietmate.history.entity.CompanionReview;
import com.vietmate.history.entity.RecommendedTrip;
import com.vietmate.history.entity.RecommendedTripStatus;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.history.repository.RecommendedTripRepository;
import com.vietmate.history.service.HistoryService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class HistoryServiceImpl implements HistoryService {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;
    private final CompanionReviewRepository companionReviewRepository;
    private final RecommendedTripRepository recommendedTripRepository;
    private final NotificationService notificationService;
    private final MessageSource messageSource;

    public HistoryServiceImpl(TripRepository tripRepository,
                              TripMemberRepository tripMemberRepository,
                              UserRepository userRepository,
                              CompanionReviewRepository companionReviewRepository,
                              RecommendedTripRepository recommendedTripRepository) {
        this(tripRepository, tripMemberRepository, userRepository, companionReviewRepository,
                recommendedTripRepository, null, buildDefaultMessageSource());
    }

    @Autowired
    public HistoryServiceImpl(TripRepository tripRepository,
                              TripMemberRepository tripMemberRepository,
                              UserRepository userRepository,
                              CompanionReviewRepository companionReviewRepository,
                              RecommendedTripRepository recommendedTripRepository,
                              @Autowired(required = false) NotificationService notificationService,
                              @Autowired(required = false) MessageSource messageSource) {
        this.tripRepository = tripRepository;
        this.tripMemberRepository = tripMemberRepository;
        this.userRepository = userRepository;
        this.companionReviewRepository = companionReviewRepository;
        this.recommendedTripRepository = recommendedTripRepository;
        this.notificationService = notificationService;
        this.messageSource = messageSource != null ? messageSource : buildDefaultMessageSource();
    }

    private static MessageSource buildDefaultMessageSource() {
        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
        ms.setBasename("messages/history");
        ms.setDefaultEncoding(StandardCharsets.UTF_8.name());
        ms.setUseCodeAsDefaultMessage(true);
        return ms;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    private User getUserByEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new AccessDeniedException(msg("history.user.not.found"));
        }
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException(msg("history.user.not.found")));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripHistoryDto> getTripHistory(String userEmail) {
        User user = getUserByEmail(userEmail);

        List<Long> activeTripIds = tripMemberRepository.findTripIds(user.getId(), MemberStatus.ACTIVE);
        if (activeTripIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<Trip> trips = tripRepository.findByIdInOrderByStartDateDesc(activeTripIds);
        List<Trip> completedTrips = trips.stream()
                .filter(t -> t.getStatus() == TripStatus.COMPLETED)
                .toList();

        return completedTrips.stream().map(trip -> {
            long memberCount = tripMemberRepository.countByTripIdAndStatus(trip.getId(), MemberStatus.ACTIVE);
            boolean isOwner = trip.getOwnerId().equals(user.getId());
            boolean isSharedRecommended = recommendedTripRepository.existsByTripId(trip.getId());
            long reviewCount = companionReviewRepository.countByTripId(trip.getId());
            String durationLabel = formatDurationLabel(trip);

            return new TripHistoryDto(
                    trip.getId(),
                    trip.getTitle(),
                    trip.getDestination(),
                    trip.getStartDate(),
                    trip.getEndDate(),
                    trip.getBudget(),
                    trip.getPartySize(),
                    memberCount,
                    isOwner,
                    isSharedRecommended,
                    reviewCount,
                    durationLabel
            );
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public TripHistoryDto getTripHistoryDetail(Long tripId, String userEmail) {
        User user = getUserByEmail(userEmail);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException(msg("history.trip.not.found")));

        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, user.getId())
                .orElseThrow(() -> new AccessDeniedException(msg("history.review.not.member")));
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new AccessDeniedException(msg("history.review.not.member"));
        }

        long memberCount = tripMemberRepository.countByTripIdAndStatus(trip.getId(), MemberStatus.ACTIVE);
        boolean isOwner = trip.getOwnerId().equals(user.getId());
        boolean isSharedRecommended = recommendedTripRepository.existsByTripId(trip.getId());
        long reviewCount = companionReviewRepository.countByTripId(trip.getId());
        String durationLabel = formatDurationLabel(trip);

        return new TripHistoryDto(
                trip.getId(),
                trip.getTitle(),
                trip.getDestination(),
                trip.getStartDate(),
                trip.getEndDate(),
                trip.getBudget(),
                trip.getPartySize(),
                memberCount,
                isOwner,
                isSharedRecommended,
                reviewCount,
                durationLabel
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanionReviewDto> getCompanionReviews(Long tripId, String userEmail) {
        User user = getUserByEmail(userEmail);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException(msg("history.trip.not.found")));

        if (trip.getStatus() != TripStatus.COMPLETED) {
            throw new BusinessException(msg("history.trip.not.completed"));
        }

        TripMember currentMember = tripMemberRepository.findByTripIdAndUserId(tripId, user.getId())
                .orElseThrow(() -> new AccessDeniedException(msg("history.review.not.member")));
        if (currentMember.getStatus() != MemberStatus.ACTIVE) {
            throw new AccessDeniedException(msg("history.review.not.member"));
        }

        List<TripMember> activeMembers = tripMemberRepository.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE);
        List<CompanionReview> myReviews = companionReviewRepository.findByTripIdAndReviewerId(tripId, user.getId());
        Map<Long, CompanionReview> reviewMap = myReviews.stream()
                .collect(Collectors.toMap(CompanionReview::getRevieweeId, Function.identity()));

        Set<Long> userIds = activeMembers.stream().map(TripMember::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        List<CompanionReviewDto> results = new ArrayList<>();
        for (TripMember m : activeMembers) {
            if (m.getUserId().equals(user.getId())) {
                continue; // Can not review self
            }
            User companion = userMap.get(m.getUserId());
            String companionName = companion != null ? companion.getFullName() : "Thành viên #" + m.getUserId();
            String companionAvatar = companion != null ? companion.getAvatarUrl() : null;
            boolean isOwner = m.getRole() == TripRole.OWNER || trip.getOwnerId().equals(m.getUserId());

            CompanionReview existing = reviewMap.get(m.getUserId());
            boolean hasReviewed = existing != null;
            Byte rating = existing != null ? existing.getRating() : null;
            Byte criteriaScore = existing != null ? existing.getCriteriaScore() : null;
            String comment = existing != null ? existing.getComment() : null;
            var createdAt = existing != null ? existing.getCreatedAt() : null;

            results.add(new CompanionReviewDto(
                    existing != null ? existing.getId() : null,
                    tripId,
                    user.getId(),
                    user.getFullName(),
                    user.getAvatarUrl(),
                    m.getUserId(),
                    companionName,
                    companionAvatar,
                    isOwner,
                    rating,
                    criteriaScore,
                    comment,
                    createdAt,
                    hasReviewed
            ));
        }

        return results;
    }

    @Override
    @Transactional
    public CompanionReviewDto submitCompanionReview(Long tripId, String userEmail, CreateReviewRequest request) {
        User reviewer = getUserByEmail(userEmail);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException(msg("history.trip.not.found")));

        if (trip.getStatus() != TripStatus.COMPLETED) {
            throw new BusinessException(msg("history.trip.not.completed"));
        }

        if (request.getRevieweeId().equals(reviewer.getId())) {
            throw new BusinessException(msg("history.review.self"));
        }

        TripMember reviewerMember = tripMemberRepository.findByTripIdAndUserId(tripId, reviewer.getId())
                .orElseThrow(() -> new AccessDeniedException(msg("history.review.not.member")));
        if (reviewerMember.getStatus() != MemberStatus.ACTIVE) {
            throw new AccessDeniedException(msg("history.review.not.member"));
        }

        TripMember revieweeMember = tripMemberRepository.findByTripIdAndUserId(tripId, request.getRevieweeId())
                .orElseThrow(() -> new BusinessException(msg("history.review.reviewee.not.member")));
        if (revieweeMember.getStatus() != MemberStatus.ACTIVE) {
            throw new BusinessException(msg("history.review.reviewee.not.member"));
        }

        if (companionReviewRepository.existsByTripIdAndReviewerIdAndRevieweeId(tripId, reviewer.getId(), request.getRevieweeId())) {
            throw new BusinessException(msg("history.review.already.reviewed"));
        }

        boolean isRevieweeOwner = revieweeMember.getRole() == TripRole.OWNER || trip.getOwnerId().equals(request.getRevieweeId());
        Byte criteriaScore = isRevieweeOwner ? request.getCriteriaScore() : null;

        CompanionReview review = new CompanionReview(
                tripId,
                reviewer.getId(),
                request.getRevieweeId(),
                request.getRating(),
                request.getComment() != null ? request.getComment().trim() : null
        );
        review.setCriteriaScore(criteriaScore);
        CompanionReview saved = companionReviewRepository.save(review);

        if (notificationService != null) {
            try {
                notificationService.notify(
                        request.getRevieweeId(),
                        NotificationType.REVIEW,
                        msg("history.review.notify.title"),
                        msg("history.review.notify.content", reviewer.getFullName(), trip.getTitle()),
                        "/trips/" + tripId + "/reviews"
                );
            } catch (Exception e) {
                // Do not fail review submission if notification fails
            }
        }

        User reviewee = userRepository.findById(request.getRevieweeId()).orElse(null);
        String revieweeName = reviewee != null ? reviewee.getFullName() : "Thành viên";
        String revieweeAvatar = reviewee != null ? reviewee.getAvatarUrl() : null;

        return new CompanionReviewDto(
                saved.getId(),
                tripId,
                reviewer.getId(),
                reviewer.getFullName(),
                reviewer.getAvatarUrl(),
                request.getRevieweeId(),
                revieweeName,
                revieweeAvatar,
                isRevieweeOwner,
                saved.getRating(),
                saved.getCriteriaScore(),
                saved.getComment(),
                saved.getCreatedAt(),
                true
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecommendedTripDto> getRecommendedTrips() {
        List<RecommendedTrip> recommended = recommendedTripRepository.findByStatusOrderByCreatedAtDesc(RecommendedTripStatus.VISIBLE);
        if (recommended.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> tripIds = recommended.stream().map(RecommendedTrip::getTripId).collect(Collectors.toSet());
        Map<Long, Trip> tripMap = tripRepository.findAllById(tripIds).stream()
                .collect(Collectors.toMap(Trip::getId, Function.identity()));

        Set<Long> userIds = recommended.stream().map(RecommendedTrip::getSharedBy).collect(Collectors.toSet());
        Map<Long, User> userMap = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return recommended.stream().map(rec -> {
            Trip trip = tripMap.get(rec.getTripId());
            User sharedUser = userMap.get(rec.getSharedBy());
            String sharedName = sharedUser != null ? sharedUser.getFullName() : "Trưởng đoàn";
            String sharedAvatar = sharedUser != null ? sharedUser.getAvatarUrl() : null;
            String durationLabel = trip != null ? formatDurationLabel(trip) : "";

            RecommendedTripDto dto = new RecommendedTripDto(
                    rec.getId(),
                    rec.getTripId(),
                    rec.getSharedBy(),
                    sharedName,
                    sharedAvatar,
                    rec.getTitle(),
                    rec.getSummary(),
                    rec.getStatus(),
                    trip != null ? trip.getDestination() : null,
                    trip != null ? trip.getStartDate() : null,
                    trip != null ? trip.getEndDate() : null,
                    trip != null ? trip.getBudget() : null,
                    trip != null ? trip.getPartySize() : null,
                    rec.getCreatedAt(),
                    durationLabel
            );
            dto.setOfficial(sharedUser != null && SAMPLE_OWNER_USERNAME.equals(sharedUser.getUsername()));
            if (trip != null) {
                dto.setDayCount(trip.getDayCount() == null ? null : trip.getDayCount().intValue());
                dto.setNightCount(trip.getNightCount() == null ? null : trip.getNightCount().intValue());
            }
            return dto;
        }).toList();
    }

    @Override
    @Transactional
    public RecommendedTripDto shareRecommendedTrip(Long tripId, String userEmail, ShareRecommendedTripRequest request) {
        User user = getUserByEmail(userEmail);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException(msg("history.trip.not.found")));

        if (trip.getStatus() != TripStatus.COMPLETED) {
            throw new BusinessException(msg("history.recommend.not.completed"));
        }

        if (!trip.getOwnerId().equals(user.getId())) {
            throw new AccessDeniedException(msg("history.recommend.only.owner"));
        }

        if (recommendedTripRepository.existsByTripId(tripId)) {
            throw new BusinessException(msg("history.recommend.already.shared"));
        }

        String title = request != null && request.getTitle() != null && !request.getTitle().isBlank()
                ? request.getTitle().trim()
                : trip.getTitle();
        String summary = request != null && request.getSummary() != null
                ? request.getSummary().trim()
                : trip.getDescription();

        RecommendedTrip rec = new RecommendedTrip(tripId, user.getId(), title, summary);
        RecommendedTrip saved = recommendedTripRepository.save(rec);

        return new RecommendedTripDto(
                saved.getId(),
                tripId,
                user.getId(),
                user.getFullName(),
                user.getAvatarUrl(),
                saved.getTitle(),
                saved.getSummary(),
                saved.getStatus(),
                trip.getDestination(),
                trip.getStartDate(),
                trip.getEndDate(),
                trip.getBudget(),
                trip.getPartySize(),
                saved.getCreatedAt(),
                formatDurationLabel(trip)
        );
    }

    @Override
    @Transactional
    public void unshareRecommendedTrip(Long tripId, String userEmail) {
        User user = getUserByEmail(userEmail);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException(msg("history.trip.not.found")));

        if (!trip.getOwnerId().equals(user.getId())) {
            throw new AccessDeniedException(msg("history.recommend.only.owner"));
        }

        recommendedTripRepository.deleteByTripId(tripId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isTripRecommended(Long tripId) {
        if (tripId == null) return false;
        return recommendedTripRepository.existsByTripId(tripId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRecommendedVisible(Long tripId) {
        if (tripId == null) return false;
        return recommendedTripRepository.findByTripId(tripId)
                .map(r -> r.getStatus() == RecommendedTripStatus.VISIBLE).orElse(false);
    }

    private String formatDurationLabel(Trip trip) {
        if (trip.getStartDate() == null || trip.getEndDate() == null) {
            return "";
        }
        long days = ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1;
        long nights = Math.max(0, days - 1);
        return days + "N" + nights + "Đ";
    }
}
