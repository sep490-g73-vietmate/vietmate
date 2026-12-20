package com.vietmate.ai.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FeasibilityResult;
import com.vietmate.ai.dto.FixSuggestion;
import com.vietmate.ai.service.FeasibilityRules;
import com.vietmate.ai.service.FeasibilityRules.StopKind;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.FeasibilityCheck;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.client.RoutesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.entity.Place;
import com.vietmate.place.repository.PlaceRepository;
import com.vietmate.place.service.impl.TripRouteServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * UC043 Check Itinerary Feasibility (GBR-01). This class only gathers the facts: places (DB cache, Geoapify places,
 * API-02/03) and travel times between consecutive stops (Geoapify routing, API-04 through {@link RoutesClient}).
 * The rules themselves are in {@link FeasibilityRules}; the result is saved in {@code feasibility_checks} and on the trip.
 */
@Service
public class FeasibilityServiceImpl implements FeasibilityService {

    private static final Logger log = LoggerFactory.getLogger(FeasibilityServiceImpl.class);

    public static final String MSG71_FEASIBLE = FeasibilityRules.MSG71_FEASIBLE;
    public static final String MSG72_MAPS_UNAVAILABLE = FeasibilityRules.MSG72_MAPS_UNAVAILABLE;

    private static final Pattern MEAL_KEYWORDS = Pattern.compile(
            "nhà hàng|quán ăn|ẩm thực|ăn sáng|ăn trưa|ăn tối|bữa sáng|bữa trưa|bữa tối|bún|phở|cơm|lẩu|nướng|bánh mì|hải sản|đặc sản|quán nhậu",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern REST_KEYWORDS = Pattern.compile(
            "nghỉ ngơi|nghỉ đêm|nhà nghỉ|khách sạn|homestay|resort|lưu trú|check-in khách sạn|nhận phòng|trả phòng|khởi hành ngày mới",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final TripRepository tripRepository;
    private final FeasibilityCheckRepository checkRepository;
    private final PlaceRepository placeRepository;
    private final PlacesClient placesClient;
    private final RoutesClient routesClient;
    private final TripPermissionService permissionService;

    public FeasibilityServiceImpl(
            TripRepository tripRepository,
            FeasibilityCheckRepository checkRepository,
            PlaceRepository placeRepository,
            PlacesClient placesClient,
            RoutesClient routesClient,
            TripPermissionService permissionService) {
        this.tripRepository = tripRepository;
        this.checkRepository = checkRepository;
        this.placeRepository = placeRepository;
        this.placesClient = placesClient;
        this.routesClient = routesClient;
        this.permissionService = permissionService;
    }

    @Override
    @Transactional
    public FeasibilityReportView check(Long tripId, Long userId, FeasibilityTriggerType triggerType) {
        if (userId != null) {
            permissionService.requireMember(tripId, userId);
        }
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));

        FeasibilityResult result = evaluate(trip);
        Optional<FeasibilityCheck> previous = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId);
        String issuesJson = writeJson(result.issues(), "[]");

        // A RECHECK keeps the AI fix suggestions of the last check; any other change makes them stale
        String fixesJson = "[]";
        if (triggerType == FeasibilityTriggerType.RECHECK) {
            fixesJson = previous.map(FeasibilityCheck::getFixSuggestions).filter(StringUtils::hasText).orElse("[]");
        }

        FeasibilityCheck entity = new FeasibilityCheck();
        entity.setTripId(tripId);
        entity.setTriggerType(triggerType != null ? triggerType : FeasibilityTriggerType.RECHECK);
        entity.setScore((byte) result.score());
        entity.setErrorCount((short) result.errorCount());
        entity.setWarningCount((short) result.warningCount());
        entity.setIssues(issuesJson);
        entity.setFixSuggestions(fixesJson);
        entity.setCheckedWithMaps(result.checkedWithMaps());
        entity.setCheckedBy(userId);
        FeasibilityCheck saved = checkRepository.save(entity);

        trip.setFeasibilityCheckedAt(LocalDateTime.now());
        trip.setFeasibilityWarnings(issuesJson);
        tripRepository.save(trip);

        return toView(saved, previous.orElse(null));
    }

    /**
     * Runs the GBR-01 rules on a trip without saving anything and without a permission check. For the AI flow
     * (UC041, UC042, UC044, Tùng) to test a draft before saving it, and for the model evaluation (W10 2.5).
     */
    @Override
    public FeasibilityResult evaluate(Trip trip) {
        List<FeasibilityRules.Day> days = new ArrayList<>();
        for (ItineraryDay day : trip.getDays()) {
            int dayNum = day.getDayNumber() == null ? 1 : day.getDayNumber().intValue();
            LocalDate date = day.getDate() != null ? day.getDate()
                    : (trip.getStartDate() == null ? null : trip.getStartDate().plusDays(dayNum - 1L));
            List<Activity> activities = new ArrayList<>(day.getActivities());
            activities.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

            List<FeasibilityRules.Stop> stops = new ArrayList<>();
            Activity prev = null;
            LatLng prevLoc = null;
            for (Activity act : activities) {
                Place cached = resolveCachedPlace(act);
                boolean custom = act.getActivityType() == ActivityType.CUSTOM && !StringUtils.hasText(act.getPlaceId());
                ResolvedPlace place = resolvePlace(act, cached, day.destinationOr(trip.getDestination()), custom);
                LatLng loc = place.location();
                if (loc != null && (act.getLatitude() == null || act.getLongitude() == null)
                        && !com.vietmate.ai.service.FixedSlotScheduleHelper.isPendingChoice(act.getPlaceId(), act.getPlaceName())) {
                    act.setLatitude(BigDecimal.valueOf(loc.latitude()).setScale(7, RoundingMode.HALF_UP));
                    act.setLongitude(BigDecimal.valueOf(loc.longitude()).setScale(7, RoundingMode.HALF_UP));
                }

                TravelLeg leg = TravelLeg.NONE;
                if (needsTravelTime(prev, act) && prevLoc != null && loc != null && !prevLoc.equals(loc)) {
                    leg = travel(prevLoc, loc, act);
                }

                stops.add(new FeasibilityRules.Stop(act.getId(), act.getPlaceName(), act.getStartTime(), act.getEndTime(),
                        act.getEstimatedCost(), kindOf(act, cached), custom, place.closed(), place.mapsAnswered(),
                        place.periods(), place.hoursLabel(), leg.minutes(), leg.answered()));
                prev = act;
                // DEF-99: a stop without a point (the drive to the second destination, an own place) breaks the
                // chain: the next leg must not be measured from the stop before it
                prevLoc = loc;
            }
            days.add(new FeasibilityRules.Day(dayNum, date, stops));
        }
        java.util.Set<String> specialCodes = new java.util.LinkedHashSet<>(
                com.vietmate.ai.service.SpecialRequestCatalog.splitCodes(trip.getAiOptions()));
        return FeasibilityRules.evaluate(new FeasibilityRules.Plan(trip.getBudget(), trip.getTravelStyle(), days, specialCodes));
    }

    @Override
    @Transactional
    public Optional<FeasibilityReportView> latestOrCheck(Long tripId, Long userId) {
        List<FeasibilityCheck> lastTwo = checkRepository.findTop2ByTripIdOrderByCreatedAtDescIdDesc(tripId);
        if (!lastTwo.isEmpty()) {
            return Optional.of(toView(lastTwo.get(0), lastTwo.size() > 1 ? lastTwo.get(1) : null));
        }
        Trip trip = tripRepository.findById(tripId).orElse(null);
        if (trip == null) {
            return Optional.empty();
        }
        boolean hasAnyActivity = trip.getDays().stream().anyMatch(d -> !d.getActivities().isEmpty());
        if (!hasAnyActivity) {
            return Optional.empty();
        }
        return Optional.of(check(tripId, userId, FeasibilityTriggerType.RECHECK));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasBlockingErrors(Long tripId) {
        return checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                .map(c -> c.getErrorCount() != null && c.getErrorCount() > 0)
                .orElse(false);
    }

    // ------------------------------------------------------------------ facts from the map service

    /** A travel time is only needed when both times are known and the activities do not overlap already. */
    private static boolean needsTravelTime(Activity prev, Activity act) {
        return prev != null && prev.getEndTime() != null && act.getStartTime() != null
                && !act.getStartTime().isBefore(prev.getEndTime());
    }

    private Place resolveCachedPlace(Activity act) {
        if (!StringUtils.hasText(act.getPlaceId())) {
            return null;
        }
        try {
            return placeRepository.findByGooglePlaceId(act.getPlaceId()).orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private ResolvedPlace resolvePlace(Activity act, Place cached, String destination, boolean isCustom) {
        LatLng actLoc = (act.getLatitude() != null && act.getLongitude() != null)
                ? new LatLng(act.getLatitude().doubleValue(), act.getLongitude().doubleValue())
                : (cached != null && cached.getLatitude() != null && cached.getLongitude() != null
                        ? new LatLng(cached.getLatitude().doubleValue(), cached.getLongitude().doubleValue())
                        : null);

        // DEF-112: an own stop whose address is outside the destination (the departure coach station) keeps its point
        boolean ownStopElsewhere = !StringUtils.hasText(act.getPlaceId())
                && TripRouteServiceImpl.addressOutside(act.getAddress(), destination);
        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);
        if (!ownStopElsewhere && actLoc != null && destCenter != null && actLoc.haversineKm(destCenter) > 110.0) {
            // Out-of-province coordinates (e.g. matched Hanoi when destination is Nha Trang)
            actLoc = null;
            act.setLatitude(null);
            act.setLongitude(null);
            if (cached != null) {
                cached.setLatitude(null);
                cached.setLongitude(null);
            }
        }

        if (isCustom) {
            // A custom place keeps only the coordinates the user pinned (CUSTOM_PLACE warning)
            return new ResolvedPlace(actLoc, false, List.of(), null, true);
        }

        if (com.vietmate.ai.service.FixedSlotScheduleHelper.isPendingChoice(act.getPlaceId(), act.getPlaceName())) {
            // Unselected meal/lodging slot uses estimated area coordinates until the user selects a specific venue
            return new ResolvedPlace(actLoc, false, List.of(), "06:00-23:59", true);
        }

        // A restaurant / hotel the owner pinned by hand: that point counts, not a place of the same name elsewhere
        if (actLoc != null && !StringUtils.hasText(act.getPlaceId())) {
            return new ResolvedPlace(actLoc, false, List.of(), null, true);
        }

        // Fast path: the place is cached with coordinates, no HTTP call
        if (cached != null && actLoc != null) {
            return new ResolvedPlace(actLoc, isClosed(cached), List.of(), cached.getOpeningHours(), true);
        }

        try {
            Optional<PlaceInfo> live = placesClient.searchPlace(act.getPlaceName(), destination);
            if (live.isPresent()) {
                PlaceInfo info = live.get();
                LatLng loc = info.location() != null ? info.location() : actLoc;
                String cachedHours = cached != null ? cached.getOpeningHours() : null;
                if (cached != null) {
                    if (loc != null && (cached.getLatitude() == null || cached.getLongitude() == null)) {
                        cached.setLatitude(BigDecimal.valueOf(loc.latitude()).setScale(7, RoundingMode.HALF_UP));
                        cached.setLongitude(BigDecimal.valueOf(loc.longitude()).setScale(7, RoundingMode.HALF_UP));
                    }
                    if (info.businessStatus() != null) {
                        cached.refreshHours(cachedHours, info.businessStatus());
                    }
                }
                return new ResolvedPlace(loc, info.closed(), info.openingPeriods(), cachedHours, true);
            }
        } catch (MapsApiException e) {
            log.debug("Place lookup failed for '{}': {}", act.getPlaceName(), e.getMessage());
            if (cached != null) {
                boolean hasCacheData = actLoc != null || StringUtils.hasText(cached.getOpeningHours())
                        || StringUtils.hasText(cached.getBusinessStatus());
                return new ResolvedPlace(actLoc, isClosed(cached), List.of(), cached.getOpeningHours(), hasCacheData);
            }
            // The map service did not answer: never invent coordinates, the activity gets MSG72
            return new ResolvedPlace(actLoc, false, List.of(), null, false);
        } catch (Exception e) {
            log.debug("Unexpected error looking up place '{}': {}", act.getPlaceName(), e.getMessage());
        }

        if (cached != null) {
            return new ResolvedPlace(actLoc, isClosed(cached), List.of(), cached.getOpeningHours(), true);
        }
        // The map service answered but does not know the place: nothing to check, no MSG72
        return new ResolvedPlace(actLoc, false, List.of(), null, true);
    }

    /** Geoapify routing (API-04) with the activity's vehicle; no route found = unknown, an error = MSG72. */
    private TravelLeg travel(LatLng from, LatLng to, Activity nextAct) {
        TravelMode mode = TravelMode.DRIVE;
        if (nextAct.getTransport() != null && nextAct.getTransport().getVehicleType() != null) {
            mode = TravelMode.fromAiMode(nextAct.getTransport().getVehicleType().name());
        }
        try {
            OptionalInt minutes = routesClient.travelMinutes(from, to, mode);
            return new TravelLeg(minutes.isPresent() ? minutes.getAsInt() : null, true);
        } catch (MapsApiException e) {
            log.debug("Route lookup failed ({}): travel time not checked (MSG72)", e.getMessage());
            return new TravelLeg(null, false);
        }
    }

    private static boolean isClosed(Place cached) {
        return "CLOSED_PERMANENTLY".equals(cached.getBusinessStatus()) || "CLOSED_TEMPORARILY".equals(cached.getBusinessStatus());
    }

    private static StopKind kindOf(Activity a, Place cached) {
        if (isMealActivity(a, cached)) {
            return StopKind.MEAL;
        }
        return isRestActivity(a, cached) ? StopKind.REST : StopKind.SIGHT;
    }

    static boolean isMealActivity(Activity a, Place cachedPlace) {
        if (a != null && (a.getActivityType() == ActivityType.MEAL
                || (a.getPlaceId() != null && a.getPlaceId().startsWith("PENDING_MEAL_")))) {
            return true;
        }
        if (cachedPlace != null && ("RESTAURANT".equalsIgnoreCase(cachedPlace.getPlaceType())
                || "FOOD".equalsIgnoreCase(cachedPlace.getPlaceType()))) {
            return true;
        }
        // a whole-day place (Tràng An, Bà Nà…) says "ăn trưa ngay trong khu" in its note but is not a meal
        if (a != null && com.vietmate.ai.service.SightTiming.isFullDay(null, a.getPlaceName())) {
            return false;
        }
        String text = ((a.getPlaceName() == null ? "" : a.getPlaceName()) + " "
                + (a.getDetails() == null ? "" : a.getDetails()) + " "
                + (a.getReason() == null ? "" : a.getReason()));
        return MEAL_KEYWORDS.matcher(text).find();
    }

    public static boolean isRestActivity(Activity a, Place cachedPlace) {
        if (a == null) {
            return false;
        }
        if (a.getActivityType() == ActivityType.STAY) {
            return true;
        }
        if (cachedPlace != null && ("HOTEL".equalsIgnoreCase(cachedPlace.getPlaceType())
                || "LODGING".equalsIgnoreCase(cachedPlace.getPlaceType()))) {
            return true;
        }
        if (StringUtils.hasText(a.getPlaceId())
                && (a.getPlaceId().startsWith("stay_") || "PENDING_LODGING".equals(a.getPlaceId()))) {
            return true;
        }
        String text = ((a.getPlaceName() == null ? "" : a.getPlaceName()) + " "
                + (a.getDetails() == null ? "" : a.getDetails()) + " "
                + (a.getReason() == null ? "" : a.getReason()));
        return REST_KEYWORDS.matcher(text).find();
    }

    // ------------------------------------------------------------------ view

    /** MSG73 when this check and the one before it could both not reach the map service; else MSG70 / MSG71. */
    private FeasibilityReportView toView(FeasibilityCheck check, FeasibilityCheck previous) {
        List<FeasibilityIssue> issues = readJson(check.getIssues(), new TypeReference<List<FeasibilityIssue>>() { }, List.of());
        List<FixSuggestion> suggestions = readJson(check.getFixSuggestions(), new TypeReference<List<FixSuggestion>>() { }, List.of());
        int errCount = check.getErrorCount() == null ? 0 : check.getErrorCount();
        int warnCount = check.getWarningCount() == null ? 0 : check.getWarningCount();
        boolean mapsFailedTwice = !check.isCheckedWithMaps() && previous != null && !previous.isCheckedWithMaps();
        return new FeasibilityReportView(
                check.getId(),
                check.getTripId(),
                check.getScore() == null ? 100 : check.getScore(),
                errCount,
                warnCount,
                check.isCheckedWithMaps(),
                check.getCreatedAt() != null ? check.getCreatedAt() : LocalDateTime.now(),
                FeasibilityRules.summary(errCount, warnCount, mapsFailedTwice),
                issues,
                suggestions,
                check.getTriggerType()
        );
    }

    private static String writeJson(Object value, String fallback) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static <T> T readJson(String json, TypeReference<T> type, T fallback) {
        if (!StringUtils.hasText(json)) {
            return fallback;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            return fallback;
        }
    }

    private record TravelLeg(Integer minutes, boolean answered) {
        static final TravelLeg NONE = new TravelLeg(null, true);
    }

    private record ResolvedPlace(LatLng location, boolean closed, List<OpeningPeriod> periods, String hoursLabel,
                                 boolean mapsAnswered) {
    }
}
