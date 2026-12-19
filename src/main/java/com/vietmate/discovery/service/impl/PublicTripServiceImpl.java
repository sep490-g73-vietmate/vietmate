package com.vietmate.discovery.service.impl;

import static com.vietmate.discovery.service.DiscoveryMessages.*;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.dto.DiscoveryViews.TripCard;
import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.entity.FavoriteTrip;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.*;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.discovery.service.MatchScoreService;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import com.vietmate.common.job.Batches;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * TODO(Long, Ánh): owner names and ratings are read with UserRepository / CompanionReviewRepository until the
 * account and history modules offer read services.
 */
@Service
public class PublicTripServiceImpl implements PublicTripService {

    static final int PAGE_SIZE = 12;

    private final PublicTripQuery tripQuery;
    private final TripCriteriaViewRepository criteriaRepository;
    private final MatchProfileRepository profileRepository;
    private final FavoriteTripRepository favoriteRepository;
    private final JoinRequestRepository requestRepository;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final CompanionReviewRepository reviewRepository;
    private final MatchScoreService matchingService;
    private final JoinEligibility eligibility;
    private final TransactionOperations tx;

    public PublicTripServiceImpl(PublicTripQuery tripQuery, TripCriteriaViewRepository criteriaRepository,
                                 MatchProfileRepository profileRepository, FavoriteTripRepository favoriteRepository,
                                 JoinRequestRepository requestRepository, TripPermissionService permissionService,
                                 UserRepository userRepository, CompanionReviewRepository reviewRepository,
                                 MatchScoreService matchingService, JoinEligibility eligibility, TransactionOperations tx) {
        this.tripQuery = tripQuery;
        this.criteriaRepository = criteriaRepository;
        this.profileRepository = profileRepository;
        this.favoriteRepository = favoriteRepository;
        this.requestRepository = requestRepository;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.reviewRepository = reviewRepository;
        this.matchingService = matchingService;
        this.eligibility = eligibility;
        this.tx = tx;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TripCard> search(DiscoveryViews.Filter f, int page, Long viewerId) {
        DiscoveryViews.Filter filter = f == null ? DiscoveryViews.Filter.none() : f;
        validate(filter);
        String text = filter.q() == null || filter.q().isBlank() ? null : "%" + filter.q().trim().toLowerCase(Locale.ROOT) + "%";
        LocalDate today = LocalDate.now();
        boolean byMatch = "match".equals(filter.sort()) && viewerId != null;
        if (byMatch) {
            // UC006 step 3: highest % first. The % is computed per viewer, so the public list is sorted in memory.
            List<Trip> all = tripQuery.search(today, text, filter.from(), filter.to(), filter.style(), filter.minBudget(),
                    filter.maxBudget(), filter.minRating(), PageRequest.of(0, Integer.MAX_VALUE, Sort.by("startDate").and(Sort.by("id")))).getContent();
            List<TripCard> sorted = new ArrayList<>(cards(all, viewerId, true));
            sorted.sort(Comparator.comparing((TripCard c) -> c.match() == null ? null : c.match().percent(),
                    Comparator.nullsLast(Comparator.reverseOrder())));
            PageRequest p = PageRequest.of(Math.max(page, 0), PAGE_SIZE);
            int from = (int) Math.min(p.getOffset(), sorted.size());
            return new PageImpl<>(sorted.subList(from, Math.min(from + PAGE_SIZE, sorted.size())), p, sorted.size());
        }
        Sort sort = switch (filter.sort() == null ? "soon" : filter.sort()) {
            case "new" -> Sort.by(Sort.Direction.DESC, "publishedAt").and(Sort.by("id"));
            case "budget" -> Sort.by(Sort.Order.asc("budget").nullsLast()).and(Sort.by("startDate"));
            default -> Sort.by("startDate").and(Sort.by("id"));
        };
        PageRequest p = PageRequest.of(Math.max(page, 0), PAGE_SIZE, sort);
        // "Ngân sách thấp" sorts by the budget of one person (group total / party size), Bắc 12/11/2026
        Page<Trip> trips = "budget".equals(filter.sort())
                ? tripQuery.searchCheapestPerPerson(today, text, filter.from(), filter.to(), filter.style(), filter.minBudget(),
                        filter.maxBudget(), filter.minRating(), PageRequest.of(Math.max(page, 0), PAGE_SIZE))
                : tripQuery.search(today, text, filter.from(), filter.to(), filter.style(), filter.minBudget(),
                        filter.maxBudget(), filter.minRating(), p);
        return new PageImpl<>(cards(trips.getContent(), viewerId, true), p, trips.getTotalElements());
    }

    /** UC006 step 5: start not after end, budgets not negative and min not above max, rating 0 – 5 (MSG04). */
    static void validate(DiscoveryViews.Filter f) {
        if (f.from() != null && f.to() != null && f.to().isBefore(f.from())) {
            throw new DiscoveryRuleException(MSG04_DATES);
        }
        if ((f.minBudget() != null && f.minBudget().signum() < 0) || (f.maxBudget() != null && f.maxBudget().signum() < 0)
                || (f.minBudget() != null && f.maxBudget() != null && f.minBudget().compareTo(f.maxBudget()) > 0)) {
            throw new DiscoveryRuleException(MSG04_BUDGET);
        }
        if (f.minRating() != null && (f.minRating() < 0 || f.minRating() > 5)) {
            throw new DiscoveryRuleException(MSG04_RATING);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public DiscoveryViews.TripDetail detail(Long tripId, Long viewerId) {
        Trip trip = tripQuery.findPublic(tripId, LocalDate.now()).orElseThrow(() -> new NotFoundException("Public trip " + tripId));
        TripCard card = cards(List.of(trip), viewerId, true).get(0);
        TripCriteriaView criteria = criteriaRepository.findByTripId(tripId).orElse(null);

        List<DiscoveryViews.Day> days = new ArrayList<>();
        for (ItineraryDay d : trip.getDays()) {
            List<DiscoveryViews.Stop> stops = new ArrayList<>();
            for (Activity a : d.getActivities()) {
                stops.add(new DiscoveryViews.Stop(a.getStartTime(), a.getEndTime(), a.getPlaceName(), a.getAddress()));
            }
            days.add(new DiscoveryViews.Day(d.getDayNumber(), d.getDate(), stops));
        }

        DiscoveryViews.JoinRequestView mine = null;
        if (viewerId != null) {
            mine = requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(tripId, viewerId)
                    .map(r -> JoinRequestServiceImpl.view(r, trip, null, LocalDateTime.now(), null, null)).orElse(null);
        }
        String refusal = eligibility.refusal(trip, viewerId, criteria, LocalDateTime.now());
        User owner = userRepository.findById(trip.getOwnerId()).orElse(null);
        Double rating = reviewRepository.getAverageRatingForUser(trip.getOwnerId());
        Long reviews = reviewRepository.countReviewsForUser(trip.getOwnerId());
        DiscoveryViews.Criteria c = criteria == null ? null : new DiscoveryViews.Criteria(criteria.getMinAge(), criteria.getMaxAge(),
                criteria.getGender(), criteria.getMinBudget(), criteria.getMaxBudget(), displayList(criteria.getInterests()),
                criteria.getTravelStyle(), criteria.getOpenSlots());
        return new DiscoveryViews.TripDetail(card, trip.getDescription(), displayList(trip.getInterests()), c, days,
                rating, reviews == null ? 0 : reviews, owner == null ? null : owner.getAvatarUrl(),
                mine, refusal == null, refusal, viewerId != null && permissionService.isActiveMember(tripId, viewerId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripCard> compare(List<Long> tripIds, Long viewerId) {
        List<Long> ids = tripIds == null ? List.of() : tripIds.stream().filter(Objects::nonNull).distinct().limit(MAX_COMPARE).toList();
        if (ids.size() < 2) {
            throw new DiscoveryRuleException("Chọn từ 2 đến " + MAX_COMPARE + " chuyến đi để so sánh.");
        }
        Map<Long, Trip> found = tripQuery.findPublic(ids, LocalDate.now()).stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        List<Trip> ordered = ids.stream().map(found::get).filter(Objects::nonNull).toList();
        return cards(ordered, viewerId, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripCard> favorites(Long userId) {
        List<Long> ids = favoriteRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(FavoriteTrip::getTripId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Trip> trips = tripQuery.findAllById(ids).stream().collect(Collectors.toMap(Trip::getId, Function.identity()));
        return cards(ids.stream().map(trips::get).filter(Objects::nonNull).toList(), userId, false);
    }

    @Override
    @Transactional
    public boolean toggleFavorite(Long tripId, Long userId) {
        Optional<FavoriteTrip> existing = favoriteRepository.findByUserIdAndTripId(userId, tripId);
        if (existing.isPresent()) {
            favoriteRepository.delete(existing.get());
            return false;
        }
        if (tripQuery.findPublic(tripId, LocalDate.now()).isEmpty()) {
            throw new DiscoveryRuleException(MSG87_NOT_ACCEPTING);   // only public trips can be saved (DR-36)
        }
        try {
            favoriteRepository.saveAndFlush(new FavoriteTrip(userId, tripId));
        } catch (DataIntegrityViolationException e) {
            // A double click saved it already (uk_favorite_trips_user_trip): it is a favourite either way.
        }
        return true;
    }

    @Override
    public int unpublishStarted(LocalDate today) {
        List<Long> due = tripQuery.findPublishedStartedIds(today);
        return Batches.run("JOB-04", due, Batches.DEFAULT_SIZE, tx, tripQuery::unpublish,
                org.slf4j.LoggerFactory.getLogger(PublicTripServiceImpl.class)).done();
    }

    /** Builds the cards of several trips with a fixed number of queries (no query per trip for owners or criteria). */
    private List<TripCard> cards(List<Trip> trips, Long viewerId, boolean listedAsPublic) {
        if (trips.isEmpty()) {
            return List.of();
        }
        List<Long> ids = trips.stream().map(Trip::getId).toList();
        Map<Long, TripCriteriaView> criteria = criteriaRepository.findByTripIdIn(ids).stream()
                .collect(Collectors.toMap(TripCriteriaView::getTripId, Function.identity(), (a, b) -> a));
        Map<Long, User> owners = userRepository.findAllById(trips.stream().map(Trip::getOwnerId).distinct().toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        MatchProfile profile = viewerId == null ? null : profileRepository.findByUserId(viewerId).orElse(null);
        Set<Long> favorites = viewerId == null ? Set.of() : new HashSet<>(favoriteRepository.findTripIds(viewerId));
        LocalDate today = LocalDate.now();

        List<TripCard> cards = new ArrayList<>();
        for (Trip t : trips) {
            TripCriteriaView c = criteria.get(t.getId());
            User owner = owners.get(t.getOwnerId());
            MatchResult match = viewerId == null || viewerId.equals(t.getOwnerId()) ? null
                    : matchingService.score(profile, c, TripBudgets.range(t), today);
            int open = eligibility.openSlots(t, c);
            // UC054: a saved trip that started, is full or was unpublished is marked "Không còn nhận thành viên"
            boolean stillPublic = listedAsPublic
                    || (t.isPublished() && t.getStatus() == TripStatus.UPCOMING && t.getStartDate().isAfter(today) && open > 0);
            cards.add(new TripCard(t.getId(), t.getTitle(), t.getDestination(), t.getStartDate(), t.getEndDate(),
                    (int) ChronoUnit.DAYS.between(t.getStartDate(), t.getEndDate()) + 1, t.getBudget(),
                    TripBudgets.min(t), TripBudgets.max(t),
                    t.getPartySize() == null ? 1 : t.getPartySize(), t.getTravelStyle(),
                    permissionService.activeMemberCount(t.getId()), open,
                    t.getOwnerId(), owner == null ? "Người dùng VietMate" : owner.getFullName(),
                    owner != null && owner.isVerified(), match == null || !match.known() ? null : match,
                    favorites.contains(t.getId()), stillPublic));
        }
        return cards;
    }

    /** Interests are stored as a JSON array (["Leo núi","Chụp ảnh"]); pages show them as "Leo núi, Chụp ảnh". */
    static String displayList(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String body = raw.trim();
        if (body.startsWith("[") && body.endsWith("]")) {
            body = body.substring(1, body.length() - 1);
        }
        String list = Arrays.stream(body.split("[,;]"))
                .map(s -> s.replace("\"", "").trim())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(", "));
        return list.isEmpty() ? null : list;
    }
}
