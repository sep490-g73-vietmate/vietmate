package com.vietmate.discovery.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.dto.DiscoveryViews.JoinRequestView;
import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.JoinRequestType;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.JoinRequestRepository;
import com.vietmate.discovery.repository.MatchProfileRepository;
import com.vietmate.discovery.repository.PublicTripQuery;
import com.vietmate.discovery.repository.TripCriteriaViewRepository;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.TripMatchingService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * TODO(Bắc): a new member is added with TripMemberRepository until TripPermissionService offers addMember.
 */
@Service
public class JoinRequestServiceImpl implements JoinRequestService {

    private static final Logger log = LoggerFactory.getLogger(JoinRequestServiceImpl.class);
    static final int MAX_MESSAGE = 500;

    private final JoinRequestRepository requestRepository;
    private final PublicTripQuery tripQuery;
    private final TripCriteriaViewRepository criteriaRepository;
    private final MatchProfileRepository profileRepository;
    private final TripMemberRepository memberRepository;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final TripMatchingService matchingService;
    private final JoinEligibility eligibility;
    private final NotificationService notificationService;
    private final Clock clock;

    public JoinRequestServiceImpl(JoinRequestRepository requestRepository, PublicTripQuery tripQuery,
                                  TripCriteriaViewRepository criteriaRepository, MatchProfileRepository profileRepository,
                                  TripMemberRepository memberRepository, TripPermissionService permissionService,
                                  UserRepository userRepository, TripMatchingService matchingService,
                                  JoinEligibility eligibility, NotificationService notificationService,
                                  Optional<Clock> clock) {
        this.requestRepository = requestRepository;
        this.tripQuery = tripQuery;
        this.criteriaRepository = criteriaRepository;
        this.profileRepository = profileRepository;
        this.memberRepository = memberRepository;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.matchingService = matchingService;
        this.eligibility = eligibility;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    // ------------------------------------------------------------------ traveler

    @Override
    @Transactional
    public Long send(Long tripId, Long userId, String message) {
        Trip trip = tripQuery.findPublic(tripId).orElseThrow(() -> new NotFoundException("Public trip " + tripId));
        TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);
        String refusal = eligibility.refusal(trip, userId, criteria, now);
        if (refusal != null) {
            throw new DiscoveryRuleException(refusal);
        }
        String text = message == null ? null : message.trim();
        if (text != null && text.length() > MAX_MESSAGE) {
            throw new DiscoveryRuleException("Lời nhắn tối đa " + MAX_MESSAGE + " ký tự.");
        }
        // An old PENDING request past 72 hours is closed first, so there is never more than one PENDING row (rule 5).
        requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(tripId, userId)
                .filter(r -> r.isOverdue(now))
                .ifPresent(r -> {
                    r.respond(JoinRequestStatus.EXPIRED, null);
                    requestRepository.save(r);
                });
        MatchResult match = matchingService.match(profileRepository.findByUserId(userId).orElse(null), criteria, now.toLocalDate());
        BigDecimal score = match.known() ? BigDecimal.valueOf(match.percent()) : null;
        JoinRequest request = new JoinRequest(tripId, userId, text == null || text.isEmpty() ? null : text, score);
        request.setCreatedAt(now);
        Long id = requestRepository.save(request).getId();
        log.info("User {} asked to join trip {} (match {})", userId, tripId, score);
        notificationService.notify(trip.getOwnerId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia mới",
                nameOf(userId) + " muốn tham gia chuyến \"" + trip.getTitle() + "\".", "/trips/" + tripId + "/join-requests");
        return id;
    }

    @Override
    @Transactional
    public void cancel(Long requestId, Long userId) {
        JoinRequest r = requestRepository.findById(requestId).orElseThrow(() -> new NotFoundException("Join request " + requestId));
        if (!r.getUserId().equals(userId) || r.getType() != JoinRequestType.REQUEST) {
            throw new AccessDeniedException("Only the sender cancels a join request");
        }
        if (r.getStatus() != JoinRequestStatus.PENDING) {
            throw new DiscoveryRuleException("Yêu cầu này đã được xử lý, không thể hủy.");
        }
        r.respond(JoinRequestStatus.CANCELLED, LocalDateTime.now(clock));
        requestRepository.save(r);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JoinRequestView> mine(Long userId) {
        List<JoinRequest> requests = requestRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(r -> r.getType() == JoinRequestType.REQUEST).toList();
        Map<Long, Trip> trips = trips(requests);
        LocalDateTime now = LocalDateTime.now(clock);
        return requests.stream().map(r -> view(r, trips.get(r.getTripId()), null, now)).toList();
    }

    // ------------------------------------------------------------------ Trip Owner

    @Override
    @Transactional(readOnly = true)
    public DiscoveryViews.TripRequests forTrip(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        List<JoinRequest> requests = requestRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .filter(r -> r.getType() == JoinRequestType.REQUEST).toList();
        Trip trip = tripQuery.findAllById(List.of(tripId)).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Trip " + tripId));
        Map<Long, User> users = userRepository.findAllById(requests.stream().map(JoinRequest::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        LocalDateTime now = LocalDateTime.now(clock);
        List<JoinRequestView> pending = new ArrayList<>();
        List<JoinRequestView> history = new ArrayList<>();
        for (JoinRequest r : requests) {
            JoinRequestView v = view(r, trip, users.get(r.getUserId()), now);
            if (r.getStatus() == JoinRequestStatus.PENDING && !v.overdue()) {
                pending.add(v);
            } else {
                history.add(v);
            }
        }
        pending.sort(Comparator.comparing(JoinRequestView::createdAt));
        TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
        return new DiscoveryViews.TripRequests(tripId, trip.getTitle(), eligibility.openSlots(trip, criteria), pending, history);
    }

    @Override
    @Transactional
    public void accept(Long tripId, Long requestId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        JoinRequest r = pendingRequest(tripId, requestId);
        Trip trip = tripQuery.findAllById(List.of(tripId)).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Trip " + tripId));
        if (trip.getStatus() == TripStatus.COMPLETED || !trip.getStartDate().isAfter(LocalDate.now(clock))) {
            throw new DiscoveryRuleException("Chuyến đi đã bắt đầu hoặc kết thúc, không thể nhận thêm thành viên.");
        }
        Optional<TripMember> existing = memberRepository.findByTripIdAndUserId(tripId, r.getUserId());
        if (existing.isPresent() && existing.get().getStatus() == MemberStatus.ACTIVE) {
            r.respond(JoinRequestStatus.APPROVED, LocalDateTime.now(clock));
            requestRepository.save(r);
            return;
        }
        TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
        if (criteria != null) {
            if (criteriaRepository.takeSlot(tripId) == 0) {
                throw new DiscoveryRuleException("Chuyến đi đã đủ người, không thể chấp nhận thêm.");
            }
            if (criteria.getOpenSlots() != null && criteria.getOpenSlots() <= 1) {
                trip.setPublished(false);   // DR-12: the last place was taken, the trip leaves the public list
            }
        } else if (eligibility.openSlots(trip, null) <= 0) {
            throw new DiscoveryRuleException("Chuyến đi đã đủ người, không thể chấp nhận thêm.");
        }
        // uk_trip_members_trip_user: someone who left before gets their old row back.
        TripMember member = existing.orElseGet(() -> new TripMember(tripId, r.getUserId(), TripRole.MEMBER));
        member.setStatus(MemberStatus.ACTIVE);
        member.setLeftAt(null);
        memberRepository.save(member);
        if (trip.getStatus() == TripStatus.DRAFT) {
            trip.setStatus(TripStatus.UPCOMING);   // rule 4: the first other member makes the itinerary a trip
        }
        r.respond(JoinRequestStatus.APPROVED, LocalDateTime.now(clock));
        requestRepository.save(r);
        log.info("Owner {} accepted join request {} of user {} for trip {}", ownerId, requestId, r.getUserId(), tripId);
        notificationService.notify(r.getUserId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia được chấp nhận",
                "Bạn đã trở thành thành viên của chuyến \"" + trip.getTitle() + "\".", "/itineraries/" + tripId);
    }

    @Override
    @Transactional
    public void reject(Long tripId, Long requestId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        JoinRequest r = pendingRequest(tripId, requestId);
        r.respond(JoinRequestStatus.REJECTED, LocalDateTime.now(clock));
        requestRepository.save(r);
        String title = tripQuery.findAllById(List.of(tripId)).stream().findFirst().map(Trip::getTitle).orElse("chuyến đi");
        notificationService.notify(r.getUserId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia bị từ chối",
                "Trưởng nhóm chuyến \"" + title + "\" đã từ chối yêu cầu của bạn.", "/discover/" + tripId);
    }

    @Override
    @Transactional
    public int expireOverdue() {
        LocalDateTime now = LocalDateTime.now(clock);
        return requestRepository.expireSentBefore(now.minus(JoinRequest.LIFETIME), now)
                + requestRepository.expireForStartedTrips(now.toLocalDate());
    }

    // ------------------------------------------------------------------ helpers

    /** A PENDING request of this trip that has not expired; an expired one is marked EXPIRED here. */
    private JoinRequest pendingRequest(Long tripId, Long requestId) {
        JoinRequest r = requestRepository.findByIdAndTripId(requestId, tripId)
                .orElseThrow(() -> new NotFoundException("Join request " + requestId));
        if (r.getType() != JoinRequestType.REQUEST) {
            throw new DiscoveryRuleException("Đề xuất thành viên được xử lý ở trang thành viên của chuyến đi.");
        }
        if (r.getStatus() != JoinRequestStatus.PENDING) {
            throw new DiscoveryRuleException("Yêu cầu này đã được xử lý.");
        }
        if (r.isOverdue(LocalDateTime.now(clock))) {
            r.respond(JoinRequestStatus.EXPIRED, null);
            requestRepository.save(r);
            throw new DiscoveryRuleException("Yêu cầu đã hết hạn (quá 72 giờ) nên không thể xử lý.");
        }
        return r;
    }

    private Map<Long, Trip> trips(List<JoinRequest> requests) {
        Set<Long> ids = requests.stream().map(JoinRequest::getTripId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : tripQuery.findAllById(ids).stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
    }

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Một người dùng");
    }

    static JoinRequestView view(JoinRequest r, Trip trip, User user, LocalDateTime now) {
        return new JoinRequestView(r.getId(), r.getTripId(), trip == null ? null : trip.getTitle(),
                trip == null ? null : trip.getStartDate(), r.getUserId(), user == null ? null : user.getFullName(),
                user == null ? null : user.getAvatarUrl(), r.getMessage(),
                r.getMatchScore() == null ? null : r.getMatchScore().intValue(), r.getStatus(), r.isOverdue(now),
                r.getCreatedAt(), r.expiresAt(), r.getRespondedAt());
    }
}
