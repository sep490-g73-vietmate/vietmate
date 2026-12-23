package com.vietmate.discovery.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.job.Batches;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.dto.DiscoveryViews.JoinRequestView;
import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.JoinRequestType;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.JoinRequestRepository;
import com.vietmate.discovery.repository.MatchProfileRepository;
import com.vietmate.discovery.repository.PublicTripQuery;
import com.vietmate.discovery.repository.TripCriteriaViewRepository;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.MatchScoreService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.vietmate.discovery.service.DiscoveryMessages.*;

/**
 * Join requests (FE-05: UC023, UC024, UC051, UC108 – UC110; DR-14, DR-15, DR-16, GBR-03, GBR-18, GBR-21).
 * Every rule is checked here on the server, even when the page already hides the button (R4 II.7.2).
 */
@Service
public class JoinRequestServiceImpl implements JoinRequestService {

    private static final Logger log = LoggerFactory.getLogger(JoinRequestServiceImpl.class);
    static final int MAX_MESSAGE = 500;
    private static final ConcurrentHashMap<String, Object> SEND_LOCKS = new ConcurrentHashMap<>();

    private final JoinRequestRepository requestRepository;
    private final PublicTripQuery tripQuery;
    private final TripCriteriaViewRepository criteriaRepository;
    private final MatchProfileRepository profileRepository;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final MatchScoreService matchScoreService;
    private final JoinEligibility eligibility;
    private final InvitationService invitationService;
    private final NotificationService notificationService;
    private final TransactionOperations tx;
    private final Clock clock;

    public JoinRequestServiceImpl(JoinRequestRepository requestRepository, PublicTripQuery tripQuery,
                                  TripCriteriaViewRepository criteriaRepository, MatchProfileRepository profileRepository,
                                  TripPermissionService permissionService, UserRepository userRepository,
                                  MatchScoreService matchScoreService, JoinEligibility eligibility,
                                  InvitationService invitationService, NotificationService notificationService,
                                  TransactionOperations tx, Optional<Clock> clock) {
        this.requestRepository = requestRepository;
        this.tripQuery = tripQuery;
        this.criteriaRepository = criteriaRepository;
        this.profileRepository = profileRepository;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.matchScoreService = matchScoreService;
        this.eligibility = eligibility;
        this.invitationService = invitationService;
        this.notificationService = notificationService;
        this.tx = tx;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    // ------------------------------------------------------------------ UC051 send

    @Override
    public Long send(Long tripId, Long userId, String message) {
        String text = message == null ? null : message.trim();
        if (text != null && text.length() > MAX_MESSAGE) {
            throw new DiscoveryRuleException(MSG03_MESSAGE_TOO_LONG);
        }
        record CreatedRequest(Long id, Long ownerId, String tripTitle, String senderName) {}
        Object lock = SEND_LOCKS.computeIfAbsent(tripId + ":" + userId, k -> new Object());
        CreatedRequest created;
        synchronized (lock) {
            created = tx.execute(status -> {
                LocalDateTime now = LocalDateTime.now(clock);
                Trip trip = trip(tripId);
                if (tripQuery.findPublic(tripId, now.toLocalDate()).isEmpty()) {
                    throw new DiscoveryRuleException(MSG87_NOT_ACCEPTING);   // full, started or unpublished
                }
                TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
                String refusal = eligibility.refusal(trip, userId, criteria, now);
                if (refusal != null) {
                    throw new DiscoveryRuleException(refusal);
                }
                // An old PENDING request past 72 hours is closed first, so there is never more than one PENDING row (DR-14).
                requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(tripId, userId)
                        .filter(r -> r.getStatus() == JoinRequestStatus.PENDING && r.isOverdue(now))
                        .ifPresent(r -> {
                            r.respond(JoinRequestStatus.EXPIRED, null);
                            requestRepository.save(r);
                        });
                // The % at the time of sending is kept for UC023 (R4 II.7.2)
                MatchResult match = matchScoreService.score(profileRepository.findByUserId(userId).orElse(null), criteria,
                        TripBudgets.range(trip), now.toLocalDate());
                BigDecimal score = match.known() ? BigDecimal.valueOf(match.percent()) : null;
                JoinRequest request = new JoinRequest(tripId, userId, text == null || text.isEmpty() ? null : text, score);
                request.setCreatedAt(now);
                Long id = requestRepository.save(request).getId();
                log.info("User {} asked to join trip {} (match {})", userId, tripId, score);
                return new CreatedRequest(id, trip.getOwnerId(), trip.getTitle(), nameOf(userId));
            });
        }
        // Notify outside the DB transaction & lock so slow SMTP never holds the lock or causes duplicate PENDING rows
        notificationService.notify(created.ownerId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia mới",
                created.senderName() + " muốn tham gia chuyến \"" + created.tripTitle() + "\".", "/trips/" + tripId + "/join-requests");
        return created.id();
    }

    // ------------------------------------------------------------------ UC023, UC024

    @Override
    @Transactional
    public void cancel(Long requestId, Long userId) {
        JoinRequest r = requestRepository.findById(requestId).orElseThrow(() -> new NotFoundException("Join request " + requestId));
        if (!r.getUserId().equals(userId) || r.getType() != JoinRequestType.REQUEST) {
            throw new AccessDeniedException("Only the sender cancels a join request");
        }
        if (r.getStatus() != JoinRequestStatus.PENDING || r.isOverdue(LocalDateTime.now(clock))) {
            throw new DiscoveryRuleException(MSG92_HANDLED);   // approved, rejected or expired in the meantime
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
        return requests.stream().map(r -> view(r, trips.get(r.getTripId()), null, now, null, null)).toList();
    }

    // ------------------------------------------------------------------ UC108 Trip Owner's list

    @Override
    @Transactional(readOnly = true)
    public DiscoveryViews.TripRequests forTrip(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        Trip trip = trip(tripId);
        List<JoinRequest> requests = requestRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        Set<Long> people = new HashSet<>();
        requests.forEach(r -> {
            people.add(r.getUserId());
            if (r.getSuggestedBy() != null) {
                people.add(r.getSuggestedBy());
            }
        });
        Map<Long, User> users = userRepository.findAllById(people).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);
        Map<Long, MatchProfile> profiles = profileRepository.findByUserIdIn(
                        requests.stream().filter(r -> r.getStatus() == JoinRequestStatus.PENDING).map(JoinRequest::getUserId).toList())
                .stream().collect(Collectors.toMap(MatchProfile::getUserId, Function.identity(), (a, b) -> a));

        List<JoinRequestView> pending = new ArrayList<>();
        List<JoinRequestView> history = new ArrayList<>();
        for (JoinRequest r : requests) {
            boolean waiting = r.getStatus() == JoinRequestStatus.PENDING && !r.isOverdue(now);
            // UC108: the % of waiting requests uses the trip's current criteria, so every row is on the same scale
            MatchResult match = waiting ? matchScoreService.score(profiles.get(r.getUserId()), criteria, TripBudgets.range(trip), now.toLocalDate()) : null;
            JoinRequestView v = view(r, trip, users.get(r.getUserId()), now, match, users.get(r.getSuggestedBy()));
            (waiting ? pending : history).add(v);
        }
        pending.sort(Comparator.comparing(JoinRequestView::currentScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(JoinRequestView::createdAt));
        return new DiscoveryViews.TripRequests(tripId, trip.getTitle(), eligibility.openSlots(trip, criteria), pending, history);
    }

    // ------------------------------------------------------------------ UC109 approve

    @Override
    @Transactional
    public String accept(Long tripId, Long requestId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        // Locked until the end of the transaction: two clicks are decided one after the other (R4 II.7.3)
        JoinRequest r = lockedPending(tripId, requestId);
        Trip trip = trip(tripId);
        LocalDateTime now = LocalDateTime.now(clock);
        if (trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.ONGOING
                || !trip.getStartDate().isAfter(now.toLocalDate())) {
            throw new DiscoveryRuleException(MSG87_NOT_ACCEPTING);   // the trip has started; JOB-02 expires the request
        }
        String name = nameOf(r.getUserId());

        if (r.getType() == JoinRequestType.SUGGESTION) {
            // GBR-18: a member's suggestion becomes an invitation; the place is taken only when it is accepted (UC020)
            String username = userRepository.findById(r.getUserId()).map(User::getUsername)
                    .orElseThrow(() -> new NotFoundException("User " + r.getUserId()));
            try {
                invitationService.invite(tripId, ownerId, username, null, null);
            } catch (MemberRuleException e) {
                throw new DiscoveryRuleException(e.getMessage());
            }
            r.respond(JoinRequestStatus.APPROVED, now);
            requestRepository.save(r);
            if (r.getSuggestedBy() != null) {
                notificationService.notify(r.getSuggestedBy(), NotificationType.JOIN_REQUEST, "Đề xuất thành viên được chấp nhận",
                        "Chủ chuyến đã mời " + name + " tham gia chuyến \"" + trip.getTitle() + "\" theo đề xuất của bạn.",
                        "/trips/" + tripId + "/members");
            }
            log.info("Owner {} turned suggestion {} of user {} into an invitation for trip {}", ownerId, requestId, r.getUserId(), tripId);
            return name;
        }

        // REQUEST: request APPROVED, member ACTIVE, one place less and DRAFT -> UPCOMING, all in this transaction (DR-15)
        if (!permissionService.isActiveMember(tripId, r.getUserId())) {
            TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);
            if (criteria != null) {
                if (criteriaRepository.takeSlot(tripId) == 0) {   // one UPDATE ... WHERE open_slots > 0: never below 0
                    throw new DiscoveryRuleException(MSG91_FULL);
                }
                if (criteria.getOpenSlots() != null && criteria.getOpenSlots() <= 1) {
                    trip.setPublished(false);   // DR-12: the last place was taken, the trip leaves SCR-20
                }
            } else if (eligibility.openSlots(trip, null) <= 0) {
                throw new DiscoveryRuleException(MSG91_FULL);
            }
            permissionService.addMember(tripId, r.getUserId());   // someone who left before gets their old row back
            if (trip.getStatus() == TripStatus.DRAFT) {
                trip.setStatus(TripStatus.UPCOMING);   // DR-52: the second member makes the itinerary a trip
            }
        }
        r.respond(JoinRequestStatus.APPROVED, now);
        requestRepository.save(r);
        // Close any lingering duplicate PENDING requests from the same user on this trip
        for (JoinRequest dup : requestRepository.findByTripIdOrderByCreatedAtDesc(tripId)) {
            if (!dup.getId().equals(r.getId())
                    && dup.getUserId().equals(r.getUserId())
                    && dup.getType() == JoinRequestType.REQUEST
                    && dup.getStatus() == JoinRequestStatus.PENDING) {
                dup.respond(JoinRequestStatus.CANCELLED, now);
                requestRepository.save(dup);
            }
        }
        log.info("Owner {} accepted join request {} of user {} for trip {}", ownerId, requestId, r.getUserId(), tripId);
        notificationService.notify(r.getUserId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia được chấp nhận",
                "Bạn đã trở thành thành viên của chuyến \"" + trip.getTitle() + "\".", "/itineraries/" + tripId);
        return name;
    }

    // ------------------------------------------------------------------ UC110 reject

    @Override
    @Transactional
    public void reject(Long tripId, Long requestId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        JoinRequest r = lockedPending(tripId, requestId);
        r.respond(JoinRequestStatus.REJECTED, LocalDateTime.now(clock));
        requestRepository.save(r);
        String title = trip(tripId).getTitle();
        notificationService.notify(r.getUserId(), NotificationType.JOIN_REQUEST, "Yêu cầu tham gia bị từ chối",
                "Chủ chuyến chuyến \"" + title + "\" đã từ chối yêu cầu của bạn.", "/discover/" + tripId);
        if (r.getType() == JoinRequestType.SUGGESTION && r.getSuggestedBy() != null) {
            notificationService.notify(r.getSuggestedBy(), NotificationType.JOIN_REQUEST, "Đề xuất thành viên bị từ chối",
                    "Chủ chuyến đã không chấp nhận đề xuất mời " + nameOf(r.getUserId()) + " vào chuyến \"" + title + "\".",
                    "/trips/" + tripId + "/members");
        }
    }

    @Override
    public int expireOverdue(LocalDateTime now) {
        List<Long> due = requestRepository.findDueIds(now.minus(JoinRequest.LIFETIME), now.toLocalDate());
        return Batches.run("JOB-02", due, Batches.DEFAULT_SIZE, tx, batch -> expireBatch(batch, now), log).done();
    }

    /** One batch of JOB-02, inside its own transaction: EXPIRED, then the sender (or the member who suggested) is told. */
    private int expireBatch(List<Long> ids, LocalDateTime now) {
        List<JoinRequest> requests = requestRepository.findAllById(ids).stream()
                .filter(r -> r.getStatus() == JoinRequestStatus.PENDING).toList();   // cancelled or decided meanwhile: skipped
        Map<Long, Trip> trips = trips(requests);
        for (JoinRequest r : requests) {
            r.respond(JoinRequestStatus.EXPIRED, null);
            requestRepository.save(r);
            Trip trip = trips.get(r.getTripId());
            String title = trip == null ? "chuyến đi" : "chuyến \"" + trip.getTitle() + "\"";
            Long to = r.getType() == JoinRequestType.SUGGESTION ? r.getSuggestedBy() : r.getUserId();
            if (to != null) {
                notificationService.notify(to, NotificationType.JOIN_REQUEST, "Yêu cầu tham gia đã hết hạn",
                        "Yêu cầu tham gia " + title + " đã hết hạn vì chưa được trả lời trong 72 giờ hoặc chuyến đã khởi hành.",
                        "/discover/" + r.getTripId());
            }
        }
        return requests.size();
    }

    // ------------------------------------------------------------------ helpers

    /** The request with a write lock; MSG92 when it is no longer waiting (cancelled, decided or past 72 hours). */
    private JoinRequest lockedPending(Long tripId, Long requestId) {
        JoinRequest r = requestRepository.findByIdForUpdate(requestId, tripId)
                .orElseThrow(() -> new NotFoundException("Join request " + requestId));
        if (r.getStatus() != JoinRequestStatus.PENDING || r.isOverdue(LocalDateTime.now(clock))) {
            throw new DiscoveryRuleException(MSG92_HANDLED);   // an overdue one is turned EXPIRED by JOB-02
        }
        return r;
    }

    private Trip trip(Long tripId) {
        return tripQuery.findAllById(List.of(tripId)).stream().findFirst().orElseThrow(() -> new NotFoundException("Trip " + tripId));
    }

    private Map<Long, Trip> trips(List<JoinRequest> requests) {
        Set<Long> ids = requests.stream().map(JoinRequest::getTripId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : tripQuery.findAllById(ids).stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
    }

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Một người dùng");
    }

    static JoinRequestView view(JoinRequest r, Trip trip, User user, LocalDateTime now, MatchResult match, User suggestedBy) {
        return new JoinRequestView(r.getId(), r.getTripId(), trip == null ? null : trip.getTitle(),
                trip == null ? null : trip.getStartDate(), r.getUserId(), user == null ? null : user.getFullName(),
                user == null ? null : user.getAvatarUrl(), r.getMessage(),
                r.getMatchScore() == null ? null : r.getMatchScore().intValue(), r.getStatus(), r.isOverdue(now),
                r.getCreatedAt(), r.expiresAt(), r.getRespondedAt(), r.getType(),
                suggestedBy == null ? null : suggestedBy.getFullName(), match);
    }
}
