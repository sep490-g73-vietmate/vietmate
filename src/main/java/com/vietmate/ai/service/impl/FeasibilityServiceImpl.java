package com.vietmate.ai.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FixSuggestion;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.FeasibilityCheck;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripTravelStyle;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * Implementation of UC043 Check Itinerary Feasibility and GBR-01.
 * Evaluates time overlaps, travel time between consecutive stops (Routes API), opening hours and closed status
 * (Places API + cached places), total budget, activity density per pace, and daily meals.
 */
@Service
public class FeasibilityServiceImpl implements FeasibilityService {

    private static final Logger log = LoggerFactory.getLogger(FeasibilityServiceImpl.class);

    public static final int MAX_TRAVEL_MINUTES = 90;
    public static final String MSG71_FEASIBLE = "Lịch trình của bạn khả thi, không phát hiện xung đột.";
    public static final String MSG72_MAPS_UNAVAILABLE =
            "Chưa kiểm tra được thời gian di chuyển hoặc giờ mở cửa bằng dữ liệu bản đồ cho hoạt động này.";

    private static final Pattern MEAL_KEYWORDS = Pattern.compile(
            "nhà hàng|quán ăn|ẩm thực|ăn sáng|ăn trưa|ăn tối|bữa sáng|bữa trưa|bữa tối|bún|phở|cơm|lẩu|nướng|bánh mì|hải sản|đặc sản|quán nhậu",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern REST_KEYWORDS = Pattern.compile(
            "nghỉ ngơi|khách sạn|homestay|resort|check-in khách sạn|nhận phòng|trả phòng",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SIMPLE_HOURS = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d-([01]\\d|2[0-3]):[0-5]\\d$");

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

        List<FeasibilityIssue> issues = new ArrayList<>();
        boolean checkedWithMaps = true;
        BigDecimal totalCost = BigDecimal.ZERO;

        int maxSightsPerDay = maxSightActivitiesForStyle(trip.getTravelStyle());
        String styleLabel = styleLabel(trip.getTravelStyle());

        for (ItineraryDay day : trip.getDays()) {
            int dayNum = day.getDayNumber() == null ? 1 : day.getDayNumber().intValue();
            LocalDate date = day.getDate() != null ? day.getDate() : trip.getStartDate().plusDays(dayNum - 1L);
            DayOfWeek dow = date.getDayOfWeek();

            List<Activity> activities = new ArrayList<>(day.getActivities());
            activities.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

            if (activities.isEmpty()) {
                continue;
            }

            int mealCount = 0;
            int sightCount = 0;
            Activity prev = null;
            LatLng prevLoc = null;

            for (Activity act : activities) {
                BigDecimal cost = act.getEstimatedCost() == null ? BigDecimal.ZERO : act.getEstimatedCost();
                totalCost = totalCost.add(cost);

                Place cachedPlace = resolveCachedPlace(act);
                if (isMealActivity(act, cachedPlace)) {
                    mealCount++;
                } else if (!isRestActivity(act, cachedPlace)) {
                    sightCount++;
                }

                // 1. Custom place warning (GBR-01: custom places not on Google Maps)
                boolean isCustom = act.getActivityType() == ActivityType.CUSTOM && !StringUtils.hasText(act.getPlaceId());
                if (isCustom) {
                    issues.add(new FeasibilityIssue(
                            "WARNING",
                            "CUSTOM_PLACE",
                            dayNum,
                            act.getId(),
                            act.getPlaceName(),
                            "Địa điểm tự thêm (\"" + act.getPlaceName() + "\") không có trên bản đồ nên không kiểm tra được giờ mở cửa."
                    ));
                }

                // 2. Resolve coordinates, business status and opening hours (Places API + DB cache)
                ResolvedPlaceInfo resolved = resolvePlaceInfo(act, cachedPlace, trip.getDestination(), isCustom);
                if (!resolved.mapsAnswered() && !isCustom) {
                    checkedWithMaps = false;
                    issues.add(new FeasibilityIssue(
                            "WARNING",
                            "MAPS_UNAVAILABLE",
                            dayNum,
                            act.getId(),
                            act.getPlaceName(),
                            MSG72_MAPS_UNAVAILABLE
                    ));
                }

                // Backfill coordinates onto activity if discovered from Maps/DB
                LatLng currLoc = resolved.location();
                if (currLoc == null) {
                    currLoc = PlacesClient.fallbackCoordinateInDestination(trip.getDestination(), act.getPlaceName());
                }
                if (currLoc != null && (act.getLatitude() == null || act.getLongitude() == null)) {
                    act.setLatitude(BigDecimal.valueOf(currLoc.latitude()).setScale(7, RoundingMode.HALF_UP));
                    act.setLongitude(BigDecimal.valueOf(currLoc.longitude()).setScale(7, RoundingMode.HALF_UP));
                }

                // 3. Closed place check (GBR-01 Error)
                if (resolved.closed()) {
                    issues.add(new FeasibilityIssue(
                            "ERROR",
                            "PLACE_CLOSED",
                            dayNum,
                            act.getId(),
                            act.getPlaceName(),
                            "Địa điểm \"" + act.getPlaceName() + "\" hiện đang đóng cửa tạm thời hoặc vĩnh viễn."
                    ));
                }

                // 4. Opening hours check (GBR-01 Error)
                LocalTime st = act.getStartTime();
                LocalTime et = act.getEndTime();
                if (st != null && et != null && !isCustom && !resolved.isOpen(dow, st, et)) {
                    String hoursDesc = StringUtils.hasText(resolved.hoursLabel())
                            ? " (giờ mở cửa: " + resolved.hoursLabel() + ")"
                            : "";
                    issues.add(new FeasibilityIssue(
                            "ERROR",
                            "OPENING_HOURS",
                            dayNum,
                            act.getId(),
                            act.getPlaceName(),
                            "Hoạt động \"" + act.getPlaceName() + "\" (" + st + " – " + et
                                    + ") nằm ngoài giờ mở cửa" + hoursDesc + "."
                    ));
                }

                // 5. Time overlap & travel time between consecutive activities (GBR-01 Error)
                if (prev != null && prev.getEndTime() != null && st != null) {
                    long gapMinutes = Duration.between(prev.getEndTime(), st).toMinutes();
                    if (gapMinutes < 0) {
                        issues.add(new FeasibilityIssue(
                                "ERROR",
                                "TIME_OVERLAP",
                                dayNum,
                                act.getId(),
                                act.getPlaceName(),
                                "Trùng giờ với hoạt động trước (\"" + prev.getPlaceName() + "\" kết thúc lúc "
                                        + prev.getEndTime() + " nhưng \"" + act.getPlaceName() + "\" bắt đầu lúc " + st + ")."
                        ));
                    } else if (prevLoc != null && currLoc != null && !prevLoc.equals(currLoc)) {
                        TravelCheckResult travel = checkTravelMinutes(prevLoc, currLoc, act);
                        if (!travel.mapsAnswered()) {
                            checkedWithMaps = false;
                        }
                        if (travel.minutes().isPresent()) {
                            int travelMins = travel.minutes().getAsInt();
                            if (travelMins > MAX_TRAVEL_MINUTES) {
                                issues.add(new FeasibilityIssue(
                                        "ERROR",
                                        "TRAVEL_TIME",
                                        dayNum,
                                        act.getId(),
                                        act.getPlaceName(),
                                        "Thời gian di chuyển từ \"" + prev.getPlaceName() + "\" đến \""
                                                + act.getPlaceName() + "\" quá xa (" + travelMins + " phút > "
                                                + MAX_TRAVEL_MINUTES + " phút)."
                                ));
                            } else if (gapMinutes < travelMins) {
                                issues.add(new FeasibilityIssue(
                                        "ERROR",
                                        "TRAVEL_TIME",
                                        dayNum,
                                        act.getId(),
                                        act.getPlaceName(),
                                        "Khoảng trống giữa \"" + prev.getPlaceName() + "\" và \""
                                                + act.getPlaceName() + "\" chỉ có " + gapMinutes
                                                + " phút, ngắn hơn thời gian di chuyển thực tế (" + travelMins + " phút)."
                                ));
                            }
                        }
                    }
                }

                prev = act;
                if (currLoc != null) {
                    prevLoc = currLoc;
                }
            }

            // 6. Pace / activity density warning (GBR-01: > 4 / 5 / 6 sightseeing activities per day)
            if (sightCount > maxSightsPerDay) {
                issues.add(new FeasibilityIssue(
                        "WARNING",
                        "PACE_DENSITY",
                        dayNum,
                        null,
                        null,
                        "Ngày " + dayNum + " có " + sightCount + " điểm tham quan (vượt mức khuyến nghị "
                                + maxSightsPerDay + " điểm/ngày cho nhịp độ " + styleLabel + ")."
                ));
            }

            // 7. Meals warning (GBR-01: fewer than 2 meals in a day)
            if (mealCount < 2) {
                issues.add(new FeasibilityIssue(
                        "WARNING",
                        "MISSING_MEALS",
                        dayNum,
                        null,
                        null,
                        "Ngày " + dayNum + " mới có " + mealCount + " bữa ăn (khuyến nghị ít nhất 2 bữa ăn/ngày)."
                ));
            }
        }

        // 8. Budget check (GBR-01 Error: estimated cost exceeds trip budget)
        if (trip.getBudget() != null && trip.getBudget().signum() > 0
                && totalCost.compareTo(trip.getBudget()) > 0) {
            BigDecimal diff = totalCost.subtract(trip.getBudget());
            issues.add(new FeasibilityIssue(
                    "ERROR",
                    "OVER_BUDGET",
                    null,
                    null,
                    null,
                    "Tổng chi phí dự kiến (" + formatVnd(totalCost) + ") vượt ngân sách chuyến đi ("
                            + formatVnd(trip.getBudget()) + ") là " + formatVnd(diff) + "."
            ));
        }

        int errorCount = (int) issues.stream().filter(FeasibilityIssue::isError).count();
        int warningCount = (int) issues.stream().filter(FeasibilityIssue::isWarning).count();
        int score = Math.max(0, 100 - 15 * errorCount - 5 * warningCount);

        String issuesJson = writeJson(issues, "[]");
        LocalDateTime now = LocalDateTime.now();

        // Keep existing fix_suggestions if this was only a RECHECK, otherwise clear stale suggestions
        String existingFixesJson = "[]";
        if (triggerType == FeasibilityTriggerType.RECHECK) {
            existingFixesJson = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                    .map(FeasibilityCheck::getFixSuggestions)
                    .filter(StringUtils::hasText)
                    .orElse("[]");
        }

        FeasibilityCheck entity = new FeasibilityCheck();
        entity.setTripId(tripId);
        entity.setTriggerType(triggerType != null ? triggerType : FeasibilityTriggerType.RECHECK);
        entity.setScore((byte) score);
        entity.setErrorCount((short) errorCount);
        entity.setWarningCount((short) warningCount);
        entity.setIssues(issuesJson);
        entity.setFixSuggestions(existingFixesJson);
        entity.setCheckedWithMaps(checkedWithMaps);
        entity.setCheckedBy(userId);
        FeasibilityCheck saved = checkRepository.save(entity);

        trip.setFeasibilityCheckedAt(now);
        trip.setFeasibilityWarnings(issuesJson);
        tripRepository.save(trip);

        return toView(saved);
    }

    @Override
    @Transactional
    public Optional<FeasibilityReportView> latestOrCheck(Long tripId, Long userId) {
        Optional<FeasibilityCheck> latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId);
        if (latest.isPresent()) {
            return Optional.of(toView(latest.get()));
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

    private ResolvedPlaceInfo resolvePlaceInfo(Activity act, Place cached, String destination, boolean isCustom) {
        LatLng actLoc = (act.getLatitude() != null && act.getLongitude() != null)
                ? new LatLng(act.getLatitude().doubleValue(), act.getLongitude().doubleValue())
                : (cached != null && cached.getLatitude() != null && cached.getLongitude() != null
                        ? new LatLng(cached.getLatitude().doubleValue(), cached.getLongitude().doubleValue())
                        : null);

        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);
        if (actLoc != null && destCenter != null && actLoc.haversineKm(destCenter) > 70.0) {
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
            if (actLoc == null && destCenter != null) {
                actLoc = PlacesClient.fallbackCoordinateInDestination(destination, act.getPlaceName());
            }
            return new ResolvedPlaceInfo(actLoc, false, List.of(), null, true);
        }

        // Fast path: if the place already has resolved coordinates in DB cache, use it without blocking on HTTP
        if (cached != null && actLoc != null) {
            boolean closed = "CLOSED_PERMANENTLY".equals(cached.getBusinessStatus())
                    || "CLOSED_TEMPORARILY".equals(cached.getBusinessStatus());
            return new ResolvedPlaceInfo(actLoc, closed, List.of(), cached.getOpeningHours(), true);
        }

        // Try live PlacesClient (API-02/API-03) when not yet cached or missing coordinates/hours
        try {
            Optional<PlaceInfo> live = placesClient.searchPlace(act.getPlaceName(), destination);
            if (live.isPresent()) {
                PlaceInfo info = live.get();
                LatLng loc = info.location() != null ? info.location() : actLoc;
                if (loc == null && destCenter != null) {
                    loc = PlacesClient.fallbackCoordinateInDestination(destination, act.getPlaceName());
                }
                String cachedHoursStr = cached != null ? cached.getOpeningHours() : null;
                if (cached != null) {
                    if (loc != null && (cached.getLatitude() == null || cached.getLongitude() == null)) {
                        cached.setLatitude(BigDecimal.valueOf(loc.latitude()).setScale(7, RoundingMode.HALF_UP));
                        cached.setLongitude(BigDecimal.valueOf(loc.longitude()).setScale(7, RoundingMode.HALF_UP));
                    }
                    if (info.businessStatus() != null) {
                        cached.refreshHours(cachedHoursStr, info.businessStatus());
                    }
                }
                return new ResolvedPlaceInfo(loc, info.closed(), info.openingPeriods(), cachedHoursStr, true);
            }
        } catch (MapsApiException e) {
            log.debug("PlacesClient lookup failed for '{}': {}", act.getPlaceName(), e.getMessage());
            // Fall back to cached DB place if available
            if (actLoc == null && destCenter != null) {
                actLoc = PlacesClient.fallbackCoordinateInDestination(destination, act.getPlaceName());
            }
            if (cached != null) {
                boolean closed = "CLOSED_PERMANENTLY".equals(cached.getBusinessStatus())
                        || "CLOSED_TEMPORARILY".equals(cached.getBusinessStatus());
                boolean hasCacheData = actLoc != null || StringUtils.hasText(cached.getOpeningHours())
                        || StringUtils.hasText(cached.getBusinessStatus());
                return new ResolvedPlaceInfo(actLoc, closed, List.of(), cached.getOpeningHours(), hasCacheData);
            }
            return new ResolvedPlaceInfo(actLoc, false, List.of(), null, actLoc != null);
        } catch (Exception e) {
            log.debug("Unexpected error looking up place '{}': {}", act.getPlaceName(), e.getMessage());
        }

        if (actLoc == null && destCenter != null) {
            actLoc = PlacesClient.fallbackCoordinateInDestination(destination, act.getPlaceName());
        }
        if (cached != null) {
            boolean closed = "CLOSED_PERMANENTLY".equals(cached.getBusinessStatus())
                    || "CLOSED_TEMPORARILY".equals(cached.getBusinessStatus());
            return new ResolvedPlaceInfo(actLoc, closed, List.of(), cached.getOpeningHours(), true);
        }
        return new ResolvedPlaceInfo(actLoc, false, List.of(), null, actLoc != null);
    }

    private TravelCheckResult checkTravelMinutes(LatLng from, LatLng to, Activity nextAct) {
        TravelMode mode = TravelMode.DRIVE;
        if (nextAct.getTransport() != null && nextAct.getTransport().getVehicleType() != null) {
            mode = TravelMode.fromAiMode(nextAct.getTransport().getVehicleType().name());
        }
        try {
            OptionalInt minutes = routesClient.travelMinutes(from, to, mode);
            if (minutes.isPresent()) {
                return new TravelCheckResult(minutes, true);
            }
            // Fallback straight-line estimate when no road route exists (e.g. island hop)
            int est = Math.max(5, (int) Math.ceil((from.haversineKm(to) / 35.0) * 60.0));
            return new TravelCheckResult(OptionalInt.of(est), true);
        } catch (MapsApiException e) {
            log.debug("RoutesClient travelMinutes failed ({}): using Haversine estimate", e.getMessage());
            int est = Math.max(5, (int) Math.ceil((from.haversineKm(to) / 35.0) * 60.0));
            return new TravelCheckResult(OptionalInt.of(est), false);
        }
    }

    static boolean isMealActivity(Activity a, Place cachedPlace) {
        if (cachedPlace != null && ("RESTAURANT".equalsIgnoreCase(cachedPlace.getPlaceType())
                || "FOOD".equalsIgnoreCase(cachedPlace.getPlaceType()))) {
            return true;
        }
        String text = ((a.getPlaceName() == null ? "" : a.getPlaceName()) + " "
                + (a.getDetails() == null ? "" : a.getDetails()) + " "
                + (a.getReason() == null ? "" : a.getReason()));
        return MEAL_KEYWORDS.matcher(text).find();
    }

    static boolean isRestActivity(Activity a, Place cachedPlace) {
        if (cachedPlace != null && ("HOTEL".equalsIgnoreCase(cachedPlace.getPlaceType())
                || "LODGING".equalsIgnoreCase(cachedPlace.getPlaceType()))) {
            return true;
        }
        String text = ((a.getPlaceName() == null ? "" : a.getPlaceName()) + " "
                + (a.getDetails() == null ? "" : a.getDetails()));
        return REST_KEYWORDS.matcher(text).find();
    }

    static int maxSightActivitiesForStyle(TripTravelStyle style) {
        if (style == null) {
            return 5;
        }
        return switch (style) {
            case RELAXED -> 4;
            case BALANCED -> 5;
            case ADVENTUROUS -> 6;
        };
    }

    private static String styleLabel(TripTravelStyle style) {
        if (style == null) {
            return "Cân bằng";
        }
        return switch (style) {
            case RELAXED -> "Thư thả";
            case BALANCED -> "Cân bằng";
            case ADVENTUROUS -> "Khám phá";
        };
    }

    private static String formatVnd(BigDecimal amount) {
        return String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", amount.longValue());
    }

    private FeasibilityReportView toView(FeasibilityCheck check) {
        List<FeasibilityIssue> issues = readJson(check.getIssues(), new TypeReference<List<FeasibilityIssue>>() { }, List.of());
        List<FixSuggestion> suggestions = readJson(check.getFixSuggestions(), new TypeReference<List<FixSuggestion>>() { }, List.of());
        int errCount = check.getErrorCount() == null ? 0 : check.getErrorCount();
        int warnCount = check.getWarningCount() == null ? 0 : check.getWarningCount();
        int totalIssues = errCount + warnCount;
        String summary = totalIssues == 0
                ? MSG71_FEASIBLE
                : "Phát hiện " + totalIssues + " vấn đề (" + errCount + " lỗi, " + warnCount
                        + " cảnh báo). Hãy kiểm tra các hoạt động được đánh dấu.";
        return new FeasibilityReportView(
                check.getId(),
                check.getTripId(),
                check.getScore() == null ? 100 : check.getScore(),
                errCount,
                warnCount,
                check.isCheckedWithMaps(),
                check.getCreatedAt() != null ? check.getCreatedAt() : LocalDateTime.now(),
                summary,
                issues,
                suggestions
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

    private record TravelCheckResult(OptionalInt minutes, boolean mapsAnswered) { }

    private record ResolvedPlaceInfo(
            LatLng location,
            boolean closed,
            List<OpeningPeriod> periods,
            String hoursLabel,
            boolean mapsAnswered
    ) {
        boolean isOpen(DayOfWeek day, LocalTime from, LocalTime to) {
            if (periods != null && !periods.isEmpty()) {
                return periods.stream().anyMatch(p -> p.covers(day, from, to));
            }
            if (StringUtils.hasText(hoursLabel)) {
                String trimmed = hoursLabel.trim();
                if (SIMPLE_HOURS.matcher(trimmed).matches()) {
                    String[] parts = trimmed.split("-");
                    LocalTime open = LocalTime.parse(parts[0]);
                    LocalTime close = LocalTime.parse(parts[1]);
                    if (close.isAfter(open)) {
                        return !from.isBefore(open) && !to.isAfter(close);
                    }
                }
            }
            return true;
        }
    }
}

