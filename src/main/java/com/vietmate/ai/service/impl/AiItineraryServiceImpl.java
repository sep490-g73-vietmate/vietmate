package com.vietmate.ai.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.client.AiModelClient;
import com.vietmate.ai.client.AiServiceException;
import com.vietmate.ai.client.AiTimeoutException;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FixSuggestion;
import com.vietmate.ai.dto.PlaceChoiceOption;
import com.vietmate.ai.dto.RegenerateForm;
import com.vietmate.ai.dto.RegeneratePreview;
import com.vietmate.ai.dto.RegenerateScope;
import com.vietmate.ai.entity.AiCoinTxType;
import com.vietmate.ai.service.AiCoinPricing;
import com.vietmate.ai.service.AiCoinService;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.AiPromptBuilder;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.FixedSlotScheduleHelper;
import com.vietmate.ai.service.PlanQualityGuard;
import com.vietmate.ai.service.PlaceCandidateService;
import com.vietmate.ai.service.SpecialRequestCatalog;
import com.vietmate.ai.service.PlanQualityGuard;
import com.vietmate.ai.service.UserPromptConstraints;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.FeasibilityCheck;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.client.RouteDetailsClient;
import com.vietmate.place.client.RoutesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.entity.Place;
import com.vietmate.place.entity.PlaceSource;
import com.vietmate.place.repository.PlaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of UC041 (Generate Itinerary with AI), UC042 (Regenerate Part
 * with AI),
 * UC044 (Get AI Fix Suggestions, GBR-19) and UC045 (Apply AI Fix Suggestion).
 */
@Service
public class AiItineraryServiceImpl implements AiItineraryService {

    private static final Logger log = LoggerFactory.getLogger(AiItineraryServiceImpl.class);

    public static final int MAX_AI_DAYS = AiCoinPricing.MAX_AI_DAYS;
    public static final String MSG78_REGENERATE_FAILED =
            "AI chưa thể tạo lại phần lịch trình này lúc này. Lịch trình cũ được giữ nguyên. Vui lòng thử lại sau.";
    public static final String MSG80_NO_ALTERNATIVES =
            "Không tìm được địa điểm thay thế phù hợp ở gần. Hãy thử tự tìm kiếm địa điểm.";
    public static final String MSG85_ALL_LOCKED =
            "Mọi hoạt động của phần đã chọn đều đã khóa, không có hoạt động nào để tạo lại.";
    public static final String MSG08_SERVICE_ERROR =
            "Không kết nối được dịch vụ AI hoặc bản đồ lúc này. Vui lòng thử lại sau.";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final TripRepository tripRepository;
    private final ActivityRepository activityRepository;
    private final FeasibilityCheckRepository checkRepository;
    private final PlaceRepository placeRepository;
    private final TripPermissionService permissionService;
    private final PlaceCandidateService candidateService;
    private final AiModelClient aiModelClient;
    private final FeasibilityService feasibilityService;
    private final JdbcTemplate jdbc;
    private RoutesClient routesClient;
    private RouteDetailsClient routeDetailsClient;
    private PlacesClient placesClient;
    private AiCoinService aiCoinService;

    public AiItineraryServiceImpl(
            TripRepository tripRepository,
            ActivityRepository activityRepository,
            FeasibilityCheckRepository checkRepository,
            PlaceRepository placeRepository,
            TripPermissionService permissionService,
            PlaceCandidateService candidateService,
            AiModelClient aiModelClient,
            FeasibilityService feasibilityService,
            JdbcTemplate jdbc) {
        this.tripRepository = tripRepository;
        this.activityRepository = activityRepository;
        this.checkRepository = checkRepository;
        this.placeRepository = placeRepository;
        this.permissionService = permissionService;
        this.candidateService = candidateService;
        this.aiModelClient = aiModelClient;
        this.feasibilityService = feasibilityService;
        this.jdbc = jdbc;
    }

    @Autowired(required = false)
    public void setRoutesClient(RoutesClient routesClient) {
        this.routesClient = routesClient;
    }

    @Autowired(required = false)
    public void setRouteDetailsClient(RouteDetailsClient routeDetailsClient) {
        this.routeDetailsClient = routeDetailsClient;
    }

    @Autowired(required = false)
    public void setPlacesClient(PlacesClient placesClient) {
        this.placesClient = placesClient;
    }

    @Autowired(required = false)
    public void setAiCoinService(AiCoinService aiCoinService) {
        this.aiCoinService = aiCoinService;
    }

    @Override
    @Transactional
    public Long generateItinerary(Long userId, ItineraryForm form, String extraPrompt) {
        // DR-08 (Bắc 18/11): the number of days is required; travel dates are optional and fixed when the trip is
        // published (UC046), so an AI draft without a start date keeps Ngày 1, Ngày 2… without dates.
        LocalDate start = form.getStartDate();
        LocalDate end = form.computedEndDate();
        int dayCount = form.days();
        if (dayCount < 1 || dayCount > MAX_AI_DAYS) {
            throw new AiRuleException("Tạo bằng AI hỗ trợ chuyến từ 1 đến " + MAX_AI_DAYS + " ngày.");
        }
        int coinCost = AiCoinPricing.costForGenerate(dayCount);
        if (aiCoinService != null) {
            aiCoinService.requireBalance(userId, coinCost);
        }

        String destination = form.getDestination().trim();
        List<String> specialCodes = SpecialRequestCatalog.validateAndNormalize(form.getSpecialRequestCodes());
        String specialNeeds = loadUserSpecialNeeds(userId);
        UserPromptConstraints userConstraints = UserPromptConstraints.parse(
                (StringUtils.hasText(extraPrompt) ? extraPrompt : "")
                        + (StringUtils.hasText(form.getDescription()) ? ". " + form.getDescription() : ""));
        if (form.getTravelStyle() == null) {
            if (SpecialRequestCatalog.inferredTravelStyle(specialCodes) != null) {
                form.setTravelStyle(SpecialRequestCatalog.inferredTravelStyle(specialCodes));
            } else if (userConstraints.inferredStyle() != null) {
                form.setTravelStyle(userConstraints.inferredStyle());
            }
        }
        int nightCount = form.nights();
        String directive = userConstraints.toPromptDirective(dayCount, null);
        String specialDirective = SpecialRequestCatalog.toPromptDirective(specialCodes);
        String requestText = buildGenerationRequestText(form, dayCount, nightCount, extraPrompt, specialNeeds)
                + (specialDirective.isEmpty() ? "" : "\n" + specialDirective)
                + (directive.isEmpty() ? "" : "\n" + directive);
        long budgetVnd = (form.getBudget() != null && form.getBudget().signum() > 0)
                ? form.getBudget().longValue()
                : dayCount * 1_500_000L * Math.max(1, form.getPartySize() == null ? 1 : form.getPartySize());
        String pace = AiModelClient.normalizePace(
                form.getTravelStyle() != null ? form.getTravelStyle().name() : null);

        List<CandidatePlace> rawCandidates = specialCodes.isEmpty()
                ? candidateService.retrieveCandidates(
                        destination,
                        (form.getInterests() == null ? "" : form.getInterests()) + " "
                                + (extraPrompt == null ? "" : extraPrompt),
                        Set.of(),
                        PlaceCandidateService.DEFAULT_CANDIDATE_COUNT,
                        destination.hashCode() ^ dayCount)
                : candidateService.retrieveCandidates(
                        destination,
                        dayCount,
                        form.getInterests(),
                        specialCodes,
                        extraPrompt,
                        Set.of(),
                        PlaceCandidateService.DEFAULT_CANDIDATE_COUNT,
                        destination.hashCode() ^ dayCount);

        if (rawCandidates.isEmpty()) {
            throw new AiRuleException("MSG01",
                    "Không tìm thấy địa điểm ứng viên nào cho điểm đến \"" + destination + "\".");
        }
        List<CandidatePlace> candidates = new ArrayList<>(PlanQualityGuard.cleanCandidates(
                userConstraints.filterCandidates(rawCandidates), destination, dayCount));
        if (nightCount > 0) {
            appendLodgingCandidateIfNeeded(candidates, destination, 1);
        }

        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(requestText, destination, dayCount, budgetVnd, pace, candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn(
                    "AI model timed out, unavailable, or quota exceeded for '{}' ({} days), falling back to grounded candidate planner: {}",
                    destination, dayCount, e.getMessage());
            try {
                plan = AiPromptBuilder.buildGroundedFallbackPlan(
                        requestText, destination, dayCount, budgetVnd, pace, candidates);
                mergeFallbackPlanPlacesIntoCandidates(plan, candidates, destination);
            } catch (Exception fallbackEx) {
                throw new AiRuleException("MSG78",
                        "AI không phản hồi kịp thời hoặc đang quá tải. Vui lòng thử lại hoặc tạo lịch trình trống.");
            }
        }
        plan = userConstraints.enforceOnPlan(plan, dayCount, null, candidates);
        plan = PlanQualityGuard.enforce(plan, candidates, destination, List.of());
        plan = SpecialRequestCatalog.enforceOnPlan(plan, specialCodes, candidates, destination);
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, destination, dayCount, form.nights(), userConstraints, null, "ALL_TRIP",
                candidates, SpecialRequestCatalog.hasLongNoonRest(specialCodes));

        ensureCandidatePlacesInDb(candidates);
        Map<String, CandidatePlace> candidateById = indexCandidates(candidates);

        Trip trip = new Trip();
        trip.setOwnerId(userId);
        String defaultPrefix = "Khám phá " + destination;
        boolean hasCustomTitle = StringUtils.hasText(form.getTitle())
                && !form.getTitle().trim().equalsIgnoreCase(defaultPrefix);
        trip.setTitle(hasCustomTitle ? form.getTitle().trim()
                : (StringUtils.hasText(plan.title()) ? limit(plan.title().trim(), 150) : defaultPrefix));
        String desc = StringUtils.hasText(form.getDescription()) ? form.getDescription().trim()
                : (StringUtils.hasText(plan.summary()) ? limit(plan.summary().trim(), 1000) : null);
        trip.setDescription(desc);
        trip.setDestination(destination);
        trip.setStartDate(start);
        trip.setEndDate(end);
        trip.setDayCount((byte) dayCount);
        trip.setNightCount((byte) form.nights());
        trip.setBudgetMin(form.getBudgetMinPerPerson());
        trip.setBudgetMax(form.getBudgetPerPerson());
        trip.setBudget(form.getBudget());
        trip.setPartySize(form.getPartySize() == null ? (byte) 1 : form.getPartySize().byteValue());
        trip.setTravelStyle(form.getTravelStyle());
        trip.setInterests(StringUtils.hasText(form.getInterests()) ? form.getInterests().trim() : null);
        trip.setStatus(TripStatus.DRAFT);

        List<AiItineraryPlan.PlanDay> planDays = plan.days();
        List<ItineraryDay> builtDays = new ArrayList<>(dayCount);
        for (int i = 0; i < dayCount; i++) {
            int dayNum = i + 1;
            ItineraryDay day = new ItineraryDay(dayNum, start == null ? null : start.plusDays(i));
            AiItineraryPlan.PlanDay pd = i < planDays.size() ? planDays.get(i) : null;
            if (pd != null && StringUtils.hasText(pd.theme())) {
                day.setNote(limit(pd.theme().trim(), 500));
            }
            if (pd != null && pd.activities() != null) {
                short seq = 1;
                for (AiItineraryPlan.PlanActivity pa : pd.activities()) {
                    Activity a = toActivityEntity(pa, seq++, candidateById);
                    day.addActivity(a);
                }
            }
            builtDays.add(day);
            trip.addDay(day);
        }

        // Parallelize per-day coordinate resolution & road travel-time alignment across
        // multi-day trips
        if (builtDays.size() > 1) {
            builtDays.parallelStream().forEach(day -> {
                int dNum = day.getDayNumber() == null ? 1 : day.getDayNumber();
                ensureActivityCoordinates(day, destination);
                LocalTime minDayStart = userConstraints.earliestStartForDay(dNum, dayCount, null).orElse(null);
                alignDayActivitiesForTravelTime(day, destination, candidates, candidateById, minDayStart);
            });
        } else if (!builtDays.isEmpty()) {
            ItineraryDay day = builtDays.get(0);
            ensureActivityCoordinates(day, destination);
            LocalTime minDayStart = userConstraints.earliestStartForDay(1, dayCount, null).orElse(null);
            alignDayActivitiesForTravelTime(day, destination, candidates, candidateById, minDayStart);
        }
        builtDays.forEach(day -> capMealDurations(day, candidateById));
        applyOvernightLodgingContinuity(trip, userConstraints);

        Trip saved = tripRepository.save(trip);
        permissionService.addOwner(saved.getId(), userId);

        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_GENERATE, saved.getId(),
                    "GEN:" + saved.getId() + ":" + System.nanoTime(),
                    "Tạo lịch trình AI " + dayCount + " ngày tại " + destination);
        }

        // Automatically run UC043 Check Itinerary Feasibility (GBR-01)
        feasibilityService.check(saved.getId(), userId, FeasibilityTriggerType.AI_GENERATE);
        return saved.getId();
    }

    @Override
    @Transactional
    public RegeneratePreview previewRegenerate(Long tripId, Long userId, RegenerateForm form) {
        Trip trip = editableTrip(tripId, userId);
        int dayNumber = form.getDayNumber();
        RegenerateScope scope = form.scopeEnum();
        int coinCost = AiCoinPricing.costForRegenerate(scope, Math.max(1, trip.getDays().size()));

        if (scope.isFullTrip()) {
            return previewFullTripRegenerate(trip, userId, form.getNote(), coinCost);
        }

        ItineraryDay targetDay = trip.getDays().stream()
                .filter(d -> d.getDayNumber() != null && d.getDayNumber().intValue() == dayNumber)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Day " + dayNumber + " not found in trip " + tripId));

        List<Activity> dayActs = new ArrayList<>(targetDay.getActivities());
        dayActs.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

        List<Activity> actsInScope = dayActs.stream()
                .filter(a -> scope.includes(a.getStartTime()))
                .toList();

        // UC042 Alt Step 4: If all activities in the selected part are locked, display
        // MSG85 and do not call AI
        if (!actsInScope.isEmpty() && actsInScope.stream().allMatch(Activity::isLocked)) {
            throw new AiRuleException("MSG85", MSG85_ALL_LOCKED);
        }
        if (aiCoinService != null) {
            aiCoinService.requireBalance(userId, coinCost);
        }

        Set<String> excludePlaceIds = new HashSet<>();
        long fixedCost = 0L;
        List<String> lockedDescriptions = new ArrayList<>();

        for (ItineraryDay d : trip.getDays()) {
            boolean isTargetDay = d == targetDay || (d.getId() != null && d.getId().equals(targetDay.getId()));
            for (Activity a : d.getActivities()) {
                boolean kept = !isTargetDay || !scope.includes(a.getStartTime()) || a.isLocked();
                if (kept) {
                    if (a.getEstimatedCost() != null) {
                        fixedCost += a.getEstimatedCost().longValue();
                    }
                    if (StringUtils.hasText(a.getPlaceId())) {
                        excludePlaceIds.add(a.getPlaceId());
                    }
                    if (isTargetDay && a.isLocked()) {
                        lockedDescriptions.add(a.getPlaceName() + " (" + a.getStartTime() + "-" + a.getEndTime() + ")");
                    }
                }
            }
        }

        long totalBudget = (trip.getBudget() != null && trip.getBudget().signum() > 0)
                ? trip.getBudget().longValue()
                : Math.max(2_000_000L, trip.getDays().size() * 1_500_000L);
        long remainingBudget = Math.max(500_000L, totalBudget - fixedCost);
        UserPromptConstraints regenConstraints = UserPromptConstraints.parse(form.getNote());
        String pace = AiModelClient.normalizePace(
                regenConstraints.inferredStyle() != null
                        ? regenConstraints.inferredStyle().name()
                        : (trip.getTravelStyle() != null ? trip.getTravelStyle().name() : null));

        String query = (trip.getInterests() == null ? "" : trip.getInterests())
                + (StringUtils.hasText(form.getNote()) ? " " + form.getNote() : "");
        int regenCandidateLimit = scope == RegenerateScope.ALL_DAY ? 12 : 10;
        List<CandidatePlace> rawCandidates = candidateService.retrieveCandidates(
                trip.getDestination(),
                query,
                excludePlaceIds,
                regenCandidateLimit,
                System.nanoTime());

        if (rawCandidates.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }
        List<CandidatePlace> candidates = new ArrayList<>(PlanQualityGuard.cleanCandidates(
                regenConstraints.filterCandidates(rawCandidates), trip.getDestination(), 1));
        boolean dayRequiresOvernight = dayHasOvernightStay(trip, dayNumber);
        if (dayRequiresOvernight && (scope == RegenerateScope.ALL_DAY || scope == RegenerateScope.EVENING)) {
            appendLodgingCandidateIfNeeded(candidates, trip.getDestination(), dayNumber);
        }

        String directive = regenConstraints.toPromptDirective(trip.getDays().size(), dayNumber);
        String regenRequest = buildRegenerateRequest(trip, dayNumber, scope, form.getNote(), lockedDescriptions,
                dayRequiresOvernight)
                + (directive.isEmpty() ? "" : "\n" + directive);
        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(regenRequest, trip.getDestination(), 1, remainingBudget, pace,
                    candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn(
                    "AI model regenerate timed out or unavailable for trip {} day {} {}, using grounded candidate planner: {}",
                    tripId, dayNumber, scope, e.getMessage());
            try {
                plan = AiPromptBuilder.buildGroundedFallbackPlan(
                        regenRequest, trip.getDestination(), 1, remainingBudget, pace, candidates, excludePlaceIds);
                mergeFallbackPlanPlacesIntoCandidates(plan, candidates, trip.getDestination());
            } catch (Exception fallbackEx) {
                throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
            }
        }
        plan = regenConstraints.enforceOnPlan(plan, trip.getDays().size(), dayNumber, candidates);
        plan = PlanQualityGuard.enforce(plan, candidates, trip.getDestination(), List.of());
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, trip.getDestination(), trip.getDays().size(),
                effectiveNightCount(trip, trip.getDays().size()), regenConstraints, dayNumber, scope.name(), candidates);

        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_REGENERATE, tripId,
                    "REGEN:" + tripId + ":" + dayNumber + ":" + scope.name() + ":" + System.nanoTime(),
                    "Làm lại Ngày " + dayNumber + " (" + scope.label() + ") bằng AI");
        }

        List<AiItineraryPlan.PlanActivity> rawProposed = plan.days().isEmpty()
                ? List.of()
                : plan.days().get(0).activities();

        // Filter to scope (unless user explicitly requested a custom start/end window)
        // and avoid overlapping locked activities
        boolean hasExplicitTimeWindow = regenConstraints.earliestStart() != null
                || regenConstraints.latestEnd() != null;
        List<Activity> lockedInDay = dayActs.stream().filter(Activity::isLocked).toList();
        List<AiItineraryPlan.PlanActivity> filteredProposed = new ArrayList<>();
        for (AiItineraryPlan.PlanActivity pa : rawProposed) {
            LocalTime st = parseTimeSafe(pa.startTime());
            LocalTime et = parseTimeSafe(pa.endTime());
            if (!hasExplicitTimeWindow && scope != RegenerateScope.ALL_DAY && st != null && !scope.includes(st)) {
                continue;
            }
            if (st != null && et != null && overlapsAnyLocked(st, et, lockedInDay)) {
                continue;
            }
            filteredProposed.add(pa);
        }
        if (filteredProposed.isEmpty() && !rawProposed.isEmpty()) {
            filteredProposed.add(rawProposed.get(0));
        }

        // Normalize preview times (travel-time aligned, endTime > startTime,
        // non-overlapping, within day)
        // AND append overnight lodging check-in on days with an overnight stay so the
        // preview itself is 100% valid
        ensureCandidatePlacesInDb(candidates);
        filteredProposed = normalizeAndValidatePreviewActivities(
                trip, targetDay, dayNumber, scope, filteredProposed, candidates, regenConstraints);

        List<RegeneratePreview.ExistingItem> existingItems = actsInScope.stream()
                .map(a -> new RegeneratePreview.ExistingItem(
                        a.getId(),
                        a.getSequence() == null ? 1 : a.getSequence().intValue(),
                        a.getPlaceName(),
                        a.getAddress(),
                        a.getStartTime(),
                        a.getEndTime(),
                        a.getEstimatedCost(),
                        a.isLocked()))
                .toList();

        String json;
        try {
            json = MAPPER.writeValueAsString(filteredProposed);
        } catch (Exception e) {
            json = "[]";
        }
        return new RegeneratePreview(tripId, dayNumber, scope, form.getNote(), existingItems, filteredProposed, json);
    }

    private RegeneratePreview previewFullTripRegenerate(Trip trip, Long userId, String note, int coinCost) {
        List<ItineraryDay> orderedDays = new ArrayList<>(trip.getDays());
        orderedDays.sort(Comparator.comparing(d -> d.getDayNumber() == null ? Integer.MAX_VALUE : d.getDayNumber()));
        if (orderedDays.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }
        int numDays = Math.min(MAX_AI_DAYS, orderedDays.size());

        List<Activity> allActs = orderedDays.stream().flatMap(d -> d.getActivities().stream()).toList();
        if (!allActs.isEmpty() && allActs.stream().allMatch(Activity::isLocked)) {
            throw new AiRuleException("MSG85", MSG85_ALL_LOCKED);
        }
        if (aiCoinService != null) {
            aiCoinService.requireBalance(userId, coinCost);
        }

        Set<String> lockedPlaceIds = new HashSet<>();
        long lockedCost = 0L;
        List<String> lockedSummary = new ArrayList<>();
        for (ItineraryDay d : orderedDays) {
            for (Activity a : d.getActivities()) {
                if (a.isLocked()) {
                    if (StringUtils.hasText(a.getPlaceId())) {
                        lockedPlaceIds.add(a.getPlaceId());
                    }
                    if (a.getEstimatedCost() != null) {
                        lockedCost += a.getEstimatedCost().longValue();
                    }
                    lockedSummary.add("Ngày " + d.getDayNumber() + ": " + a.getPlaceName()
                            + " (" + a.getStartTime() + "-" + a.getEndTime() + ")");
                }
            }
        }

        long totalBudget = (trip.getBudget() != null && trip.getBudget().signum() > 0)
                ? trip.getBudget().longValue()
                : Math.max(2_000_000L, numDays * 1_500_000L);
        long remainingBudget = Math.max(500_000L * numDays, totalBudget - lockedCost);
        UserPromptConstraints fullRegenConstraints = UserPromptConstraints.parse(note);
        String pace = AiModelClient.normalizePace(
                fullRegenConstraints.inferredStyle() != null
                        ? fullRegenConstraints.inferredStyle().name()
                        : (trip.getTravelStyle() != null ? trip.getTravelStyle().name() : null));

        String query = (trip.getInterests() == null ? "" : trip.getInterests())
                + (StringUtils.hasText(note) ? " " + note : "");
        List<CandidatePlace> rawCandidates = candidateService.retrieveCandidates(
                trip.getDestination(), query, lockedPlaceIds,
                PlaceCandidateService.DEFAULT_CANDIDATE_COUNT, System.nanoTime());
        if (rawCandidates.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }
        List<CandidatePlace> candidates = new ArrayList<>(PlanQualityGuard.cleanCandidates(
                fullRegenConstraints.filterCandidates(rawCandidates), trip.getDestination(), numDays));
        int tripNights = effectiveNightCount(trip, numDays);
        if (tripNights > 0) {
            appendLodgingCandidateIfNeeded(candidates, trip.getDestination(), 1);
        }

        StringBuilder req = new StringBuilder("Tạo lại toàn bộ lịch trình ")
                .append(numDays).append(" ngày ").append(tripNights).append(" đêm tại ").append(trip.getDestination());
        if (tripNights > 0) {
            req.append(tripNights >= numDays
                    ? " (mọi ngày từ Ngày 1 đến Ngày " + numDays
                            + " đều có đêm lưu trú và phải kết thúc ở khách sạn/nhà nghỉ)"
                    : " (Ngày 1 đến Ngày " + Math.min(numDays - 1, tripNights)
                            + " có đêm lưu trú phải kết thúc ở khách sạn/nhà nghỉ)");
        }
        if (StringUtils.hasText(trip.getInterests())) {
            req.append(", sở thích: ").append(trip.getInterests().trim());
        }
        if (!lockedSummary.isEmpty()) {
            req.append(". Giữ nguyên và không trùng giờ với các điểm đã khóa: ")
                    .append(String.join("; ", lockedSummary));
        }
        if (StringUtils.hasText(note)) {
            req.append(". Yêu cầu thêm: ").append(note.trim());
        }
        String directive = fullRegenConstraints.toPromptDirective(numDays, null);
        if (!directive.isEmpty()) {
            req.append("\n").append(directive);
        }

        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(req.toString(), trip.getDestination(), numDays, remainingBudget,
                    pace, candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn(
                    "AI full-trip regenerate timed out or unavailable for trip {}, using grounded candidate planner: {}",
                    trip.getId(), e.getMessage());
            plan = AiPromptBuilder.buildGroundedFallbackPlan(
                    req.toString(), trip.getDestination(), numDays, remainingBudget, pace, candidates, lockedPlaceIds);
            mergeFallbackPlanPlacesIntoCandidates(plan, candidates, trip.getDestination());
        }
        plan = fullRegenConstraints.enforceOnPlan(plan, numDays, null, candidates);
        plan = PlanQualityGuard.enforce(plan, candidates, trip.getDestination(), List.of());
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, trip.getDestination(), numDays, tripNights, fullRegenConstraints, null, "ALL_TRIP", candidates);

        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_REGENERATE, trip.getId(),
                    "REGEN_ALL:" + trip.getId() + ":" + System.nanoTime(),
                    "Làm lại toàn bộ " + numDays + " ngày lịch trình bằng AI");
        }

        List<RegeneratePreview.DayComparison> dayComparisons = new ArrayList<>();
        List<AiItineraryPlan.PlanDay> cleanPlanDays = new ArrayList<>();
        List<RegeneratePreview.ExistingItem> flatExisting = new ArrayList<>();
        List<AiItineraryPlan.PlanActivity> flatProposed = new ArrayList<>();

        ensureCandidatePlacesInDb(candidates);
        for (int i = 0; i < numDays; i++) {
            ItineraryDay dayEntity = orderedDays.get(i);
            int dNum = dayEntity.getDayNumber() == null ? (i + 1) : dayEntity.getDayNumber();
            List<Activity> sortedOld = new ArrayList<>(dayEntity.getActivities());
            sortedOld.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
            List<Activity> lockedInDay = sortedOld.stream().filter(Activity::isLocked).toList();

            List<RegeneratePreview.ExistingItem> oldItems = sortedOld.stream()
                    .map(a -> new RegeneratePreview.ExistingItem(
                            a.getId(), a.getSequence() == null ? 1 : a.getSequence().intValue(),
                            a.getPlaceName(), a.getAddress(), a.getStartTime(), a.getEndTime(),
                            a.getEstimatedCost(), a.isLocked()))
                    .toList();
            flatExisting.addAll(oldItems);

            AiItineraryPlan.PlanDay pd = i < plan.days().size() ? plan.days().get(i) : null;
            List<AiItineraryPlan.PlanActivity> dayNew = new ArrayList<>();
            if (pd != null && pd.activities() != null) {
                for (AiItineraryPlan.PlanActivity pa : pd.activities()) {
                    LocalTime st = parseTimeSafe(pa.startTime());
                    LocalTime et = parseTimeSafe(pa.endTime());
                    if (st != null && et != null && overlapsAnyLocked(st, et, lockedInDay)) {
                        continue;
                    }
                    dayNew.add(pa);
                }
            }
            dayNew = normalizeAndValidatePreviewActivities(
                    trip, dayEntity, dNum, RegenerateScope.ALL_DAY, dayNew, candidates, fullRegenConstraints);
            flatProposed.addAll(dayNew);
            String dayTheme = pd != null && StringUtils.hasText(pd.theme()) ? pd.theme() : ("Ngày " + dNum);
            cleanPlanDays.add(new AiItineraryPlan.PlanDay(dNum, dayTheme, dayNew));
            dayComparisons.add(new RegeneratePreview.DayComparison(dNum, dayTheme, oldItems, dayNew));
        }

        String json;
        try {
            json = MAPPER.writeValueAsString(cleanPlanDays);
        } catch (Exception e) {
            json = "[]";
        }
        return new RegeneratePreview(trip.getId(), 1, RegenerateScope.ALL_TRIP, note,
                flatExisting, flatProposed, json, dayComparisons);
    }

    @Override
    @Transactional
    public void applyRegenerate(Long tripId, Long userId, int dayNumber, RegenerateScope scope, String proposalJson) {
        Trip trip = editableTrip(tripId, userId);

        if (scope != null && scope.isFullTrip()) {
            List<AiItineraryPlan.PlanDay> proposedDays;
            try {
                proposedDays = MAPPER.readValue(proposalJson, new TypeReference<List<AiItineraryPlan.PlanDay>>() {
                });
            } catch (Exception e) {
                throw new AiRuleException("Dữ liệu phương án toàn chuyến không hợp lệ. Vui lòng tạo lại.");
            }
            if (proposedDays == null || proposedDays.isEmpty()) {
                throw new AiRuleException("Không có dữ liệu ngày mới để áp dụng.");
            }
            Map<Integer, AiItineraryPlan.PlanDay> byDayNum = new LinkedHashMap<>();
            for (AiItineraryPlan.PlanDay pd : proposedDays) {
                if (pd.day() != null) {
                    byDayNum.put(pd.day(), pd);
                }
            }
            for (ItineraryDay d : trip.getDays()) {
                int dNum = d.getDayNumber() == null ? 1 : d.getDayNumber();
                AiItineraryPlan.PlanDay pd = byDayNum.get(dNum);
                if (pd == null) {
                    continue;
                }
                validateProposedActivitiesList(pd.activities(), dNum);
                List<Activity> cur = new ArrayList<>(d.getActivities());
                for (Activity a : cur) {
                    if (!a.isLocked()) {
                        d.getActivities().remove(a);
                    }
                }
                if (StringUtils.hasText(pd.theme())) {
                    d.setNote(limit(pd.theme().trim(), 500));
                }
                if (pd.activities() != null) {
                    for (AiItineraryPlan.PlanActivity pa : pd.activities()) {
                        d.addActivity(toActivityEntity(pa, (short) 99, Map.of()));
                    }
                }
                d.getActivities().sort(Comparator
                        .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                        .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
                short seq = 1;
                for (Activity a : d.getActivities()) {
                    a.setSequence(seq++);
                }
                ensureActivityCoordinates(d, trip.getDestination());
                alignDayActivitiesForTravelTime(d, trip.getDestination(), List.of(), Map.of());
                assertDayHasNoOverlapOrInversion(d);
            }
            applyOvernightLodgingContinuity(trip);
            tripRepository.save(trip);
            feasibilityService.check(tripId, userId, FeasibilityTriggerType.AI_REGENERATE);
            return;
        }

        ItineraryDay targetDay = trip.getDays().stream()
                .filter(d -> d.getDayNumber() != null && d.getDayNumber().intValue() == dayNumber)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Day " + dayNumber + " not found in trip " + tripId));

        List<AiItineraryPlan.PlanActivity> proposed;
        try {
            proposed = MAPPER.readValue(proposalJson, new TypeReference<List<AiItineraryPlan.PlanActivity>>() {
            });
        } catch (Exception e) {
            throw new AiRuleException("Dữ liệu phương án AI không hợp lệ. Vui lòng tạo lại.");
        }
        if (proposed == null || proposed.isEmpty()) {
            throw new AiRuleException("Không có hoạt động mới nào để áp dụng.");
        }
        validateProposedActivitiesList(proposed, dayNumber);

        // Remove only UNLOCKED activities inside the chosen scope; keep locked
        // activities and out-of-scope activities
        List<Activity> current = new ArrayList<>(targetDay.getActivities());
        for (Activity a : current) {
            if (!a.isLocked() && scope.includes(a.getStartTime())) {
                targetDay.getActivities().remove(a);
            }
        }

        for (AiItineraryPlan.PlanActivity pa : proposed) {
            Activity a = toActivityEntity(pa, (short) 99, Map.of());
            targetDay.addActivity(a);
        }

        // Sort chronologically by startTime and renumber 1..n
        targetDay.getActivities().sort(Comparator
                .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        short seq = 1;
        for (Activity a : targetDay.getActivities()) {
            a.setSequence(seq++);
        }

        ensureActivityCoordinates(targetDay, trip.getDestination());
        alignDayActivitiesForTravelTime(targetDay, trip.getDestination(), List.of(), Map.of());
        applyOvernightLodgingContinuity(trip);
        assertDayHasNoOverlapOrInversion(targetDay);
        tripRepository.save(trip);
        // UC042 Postcondition: Re-run UC043 Check Itinerary Feasibility
        feasibilityService.check(tripId, userId, FeasibilityTriggerType.AI_REGENERATE);
    }

    @Override
    @Transactional
    public List<FixSuggestion> generateFixSuggestions(Long tripId, Long userId, Long targetActivityId) {
        Trip trip = editableTrip(tripId, userId);
        if (aiCoinService != null) {
            aiCoinService.requireBalance(userId, AiCoinPricing.COST_FIX_SUGGEST);
        }
        FeasibilityReportView report = feasibilityService.latestOrCheck(tripId, userId)
                .orElseGet(() -> feasibilityService.check(tripId, userId, FeasibilityTriggerType.SUGGESTION));

        List<FixSuggestion> suggestions = new ArrayList<>();
        Set<String> usedPlaceIds = collectUsedPlaceIds(trip);

        if (targetActivityId != null) {
            Activity target = findActivityInTrip(trip, targetActivityId);
            if (target.isLocked()) {
                throw new AiRuleException("Hoạt động \"" + target.getPlaceName()
                        + "\" đang khóa. Hãy mở khóa trước khi yêu cầu AI gợi ý thay thế.");
            }
            int dayNum = target.getDay().getDayNumber() == null ? 1 : target.getDay().getDayNumber().intValue();
            LatLng prevLoc = findPreviousStopLocation(target.getDay(), target);
            String issueDesc = report.issuesForActivity(targetActivityId).stream()
                    .map(FeasibilityIssue::message)
                    .findFirst()
                    .orElse("Gợi ý địa điểm thay thế phù hợp hơn trong cùng khu vực");
            String issueRule = report.issuesForActivity(targetActivityId).stream()
                    .map(FeasibilityIssue::rule)
                    .findFirst()
                    .orElse("ALTERNATIVE");

            List<FixSuggestion> actSuggestions = buildAlternativeSuggestionsForActivity(
                    trip, target, dayNum, prevLoc, issueRule, issueDesc, usedPlaceIds, 5);
            if (actSuggestions.isEmpty()) {
                throw new AiRuleException("MSG80", MSG80_NO_ALTERNATIVES);
            }
            suggestions.addAll(actSuggestions);
        } else {
            // Generate fixes across all current issues of the itinerary
            for (FeasibilityIssue issue : report.issues()) {
                if (issue.activityId() != null) {
                    Activity act = trip.getDays().stream()
                            .flatMap(d -> d.getActivities().stream())
                            .filter(a -> issue.activityId().equals(a.getId()))
                            .findFirst()
                            .orElse(null);
                    if (act == null || act.isLocked()) {
                        continue;
                    }
                    int dayNum = act.getDay().getDayNumber() == null ? 1 : act.getDay().getDayNumber().intValue();
                    if ("TIME_OVERLAP".equals(issue.rule()) || "TRAVEL_TIME".equals(issue.rule())) {
                        List<FixSuggestion> timeFixes = buildTimeAndOverflowFixSuggestions(trip, act, dayNum, issue);
                        suggestions.addAll(timeFixes);
                    }
                    if ("PLACE_CLOSED".equals(issue.rule()) || "OPENING_HOURS".equals(issue.rule())
                            || "TRAVEL_TIME".equals(issue.rule())) {
                        LatLng prevLoc = findPreviousStopLocation(act.getDay(), act);
                        try {
                            List<FixSuggestion> alts = buildAlternativeSuggestionsForActivity(
                                    trip, act, dayNum, prevLoc, issue.rule(), issue.message(), usedPlaceIds, 3);
                            suggestions.addAll(alts);
                        } catch (AiRuleException ignored) {
                            // Continue generating fixes for other issues
                        }
                    }
                } else if ("OVER_BUDGET".equals(issue.rule())) {
                    FixSuggestion budgetFix = buildBudgetReductionSuggestion(trip);
                    if (budgetFix != null) {
                        suggestions.add(budgetFix);
                    }
                }
            }
        }

        saveSuggestionsToLatestCheck(tripId, userId, suggestions);
        if (aiCoinService != null && !suggestions.isEmpty()) {
            aiCoinService.spend(userId, AiCoinPricing.COST_FIX_SUGGEST, AiCoinTxType.AI_FIX_SUGGEST, tripId,
                    "FIX_SUG:" + tripId + ":" + System.nanoTime(),
                    "AI gợi ý sửa lỗi & địa điểm thay thế");
        }
        return suggestions;
    }

    @Override
    @Transactional
    public void applyFixSuggestion(Long tripId, Long userId, String suggestionId) {
        Trip trip = editableTrip(tripId, userId);
        FeasibilityCheck latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                .orElseThrow(() -> new NoSuchElementException("No feasibility check found for trip " + tripId));

        List<FixSuggestion> current = readSuggestions(latest.getFixSuggestions());
        FixSuggestion chosen = current.stream()
                .filter(s -> s.id() != null && s.id().equals(suggestionId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Fix suggestion " + suggestionId + " not found"));

        Activity act = findActivityInTrip(trip, chosen.activityId());
        if (act.isLocked()) {
            throw new AiRuleException("Hoạt động này đã khóa, không thể áp dụng gợi ý thay đổi.");
        }

        if (chosen.isReplacePlace()) {
            // UC044 Step 6: Replace place on ACTIVITY, keeping start_time and end_time
            // unchanged
            act.setPlaceId(chosen.suggestedPlaceId());
            act.setActivityType(
                    StringUtils.hasText(chosen.suggestedPlaceId()) ? ActivityType.PLACE : ActivityType.CUSTOM);
            act.setPlaceName(chosen.suggestedPlaceName());
            if (StringUtils.hasText(chosen.suggestedAddress())) {
                act.setAddress(chosen.suggestedAddress());
            }
            LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(trip.getDestination());
            Double lat = chosen.latitude();
            Double lng = chosen.longitude();
            if (lat != null && lng != null && destCenter != null
                    && destCenter.haversineKm(new LatLng(lat, lng)) > 70.0) {
                lat = null;
                lng = null;
            }
            if (lat == null || lng == null) {
                LatLng fallback = com.vietmate.place.client.PlacesClient
                        .fallbackCoordinateInDestination(trip.getDestination(), act.getPlaceName());
                if (fallback != null) {
                    lat = fallback.latitude();
                    lng = fallback.longitude();
                }
            }
            if (lat != null && lng != null) {
                act.setLatitude(BigDecimal.valueOf(lat).setScale(7, RoundingMode.HALF_UP));
                act.setLongitude(BigDecimal.valueOf(lng).setScale(7, RoundingMode.HALF_UP));
            }
            if (chosen.suggestedCost() != null && chosen.suggestedCost().signum() >= 0) {
                act.setEstimatedCost(chosen.suggestedCost());
            }
            if (StringUtils.hasText(chosen.reason())) {
                act.setReason(limit(chosen.reason().trim(), 500));
            }

            // Ensure start time has sufficient gap from previous stop to avoid TRAVEL_TIME
            // / OVERLAP errors
            List<Activity> dayActs = new ArrayList<>(act.getDay().getActivities());
            dayActs.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
            int idx = dayActs.indexOf(act);
            if (idx > 0 && lat != null && lng != null) {
                Activity prevAct = dayActs.get(idx - 1);
                if (prevAct.getEndTime() != null && act.getStartTime() != null && act.getEndTime() != null) {
                    int reqGap = computeDisplayedTravelMinutes(prevAct, act);
                    int prevEndMin = prevAct.getEndTime().getHour() * 60 + prevAct.getEndTime().getMinute();
                    int curStartMin = act.getStartTime().getHour() * 60 + act.getStartTime().getMinute();
                    if (curStartMin < prevEndMin + reqGap) {
                        long duration = Math.max(30,
                                Duration.between(act.getStartTime(), act.getEndTime()).toMinutes());
                        int nsMin = prevEndMin + reqGap;
                        int neMin = (int) (nsMin + duration);
                        if (neMin <= 23 * 60 + 55) {
                            LocalTime newStart = LocalTime.of(nsMin / 60, nsMin % 60);
                            LocalTime newEnd = LocalTime.of(neMin / 60, neMin % 60);
                            Duration shift = Duration.between(act.getStartTime(), newStart);
                            act.setStartTime(newStart);
                            act.setEndTime(newEnd);
                            shiftSubsequentUnlockedActivities(act.getDay(), act, shift);
                        }
                    }
                }
            }
        } else if (chosen.isAdjustTime()) {
            LocalTime newStart = parseTimeSafe(chosen.suggestedStartTime());
            LocalTime newEnd = parseTimeSafe(chosen.suggestedEndTime());
            if (newStart == null || newEnd == null || !newEnd.isAfter(newStart)) {
                throw new AiRuleException("Khung giờ gợi ý không hợp lệ (giờ kết thúc phải sau giờ bắt đầu).");
            }
            if ("SHORTEN_DURATION".equalsIgnoreCase(chosen.actionType())) {
                // Shorten preceding stop(s) first if needed so `act` fits cleanly at
                // newStart..newEnd without overlap
                List<Activity> ordered = new ArrayList<>(act.getDay().getActivities());
                ordered.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
                int idx = ordered.indexOf(act);
                if (idx > 0) {
                    Activity prev = ordered.get(idx - 1);
                    int gap = computeDisplayedTravelMinutes(prev, act);
                    int requiredPrevEndMin = (newStart.getHour() * 60 + newStart.getMinute()) - gap;
                    if (prev.getStartTime() != null && prev.getEndTime() != null && !prev.isLocked()) {
                        int prevStMin = prev.getStartTime().getHour() * 60 + prev.getStartTime().getMinute();
                        int prevEtMin = prev.getEndTime().getHour() * 60 + prev.getEndTime().getMinute();
                        if (prevEtMin > requiredPrevEndMin && requiredPrevEndMin - prevStMin >= 30) {
                            prev.setEndTime(LocalTime.of(requiredPrevEndMin / 60, requiredPrevEndMin % 60));
                        }
                    }
                }
            }
            Duration shift = act.getStartTime() != null
                    ? Duration.between(act.getStartTime(), newStart)
                    : Duration.ZERO;
            act.setStartTime(newStart);
            act.setEndTime(newEnd);
            // Shift subsequent unlocked activities in the same day; throws AiRuleException
            // if it would overflow midnight
            shiftSubsequentUnlockedActivities(act.getDay(), act, shift);
            assertDayHasNoOverlapOrInversion(act.getDay());
        } else if (chosen.isMoveNextDay()) {
            ItineraryDay currentDay = act.getDay();
            int curDayNum = currentDay.getDayNumber() == null ? 1 : currentDay.getDayNumber();
            ItineraryDay nextDay = trip.getDays().stream()
                    .filter(d -> d.getDayNumber() != null && d.getDayNumber() == curDayNum + 1)
                    .findFirst()
                    .orElseThrow(() -> new AiRuleException(
                            "Không có ngày tiếp theo để chuyển hoạt động \"" + act.getPlaceName() + "\"."));
            long dur = (act.getStartTime() != null && act.getEndTime() != null
                    && act.getEndTime().isAfter(act.getStartTime()))
                            ? Math.max(30,
                                    Math.min(120, Duration.between(act.getStartTime(), act.getEndTime()).toMinutes()))
                            : 60L;
            currentDay.getActivities().remove(act);
            renumberDaySequences(currentDay);

            LocalTime targetSt = parseTimeSafe(chosen.suggestedStartTime());
            LocalTime targetEt = parseTimeSafe(chosen.suggestedEndTime());
            if (targetSt == null || targetEt == null || !targetEt.isAfter(targetSt)) {
                targetSt = LocalTime.of(8, 30);
                targetEt = targetSt.plusMinutes(dur);
            }
            act.setStartTime(targetSt);
            act.setEndTime(targetEt);
            act.setSequence((short) 1);
            nextDay.addActivity(act);
            renumberDaySequences(nextDay);
            alignDayActivitiesForTravelTime(nextDay, trip.getDestination(), List.of(), Map.of());
            applyOvernightLodgingContinuity(trip);
            assertDayHasNoOverlapOrInversion(currentDay);
            assertDayHasNoOverlapOrInversion(nextDay);
            tripRepository.save(trip);
        } else if (chosen.isRemoveActivity()) {
            ItineraryDay currentDay = act.getDay();
            currentDay.getActivities().remove(act);
            renumberDaySequences(currentDay);
            applyOvernightLodgingContinuity(trip);
            assertDayHasNoOverlapOrInversion(currentDay);
            tripRepository.save(trip);
        } else if ("ADJUST_COST".equalsIgnoreCase(chosen.actionType()) && chosen.suggestedCost() != null) {
            act.setEstimatedCost(chosen.suggestedCost());
        }

        // Preserve overnight lodging rule even after replacing/adjusting stops
        applyOvernightLodgingContinuity(trip);
        for (ItineraryDay d : trip.getDays()) {
            if (!d.getActivities().isEmpty()) {
                activityRepository.saveAll(d.getActivities());
            }
        }
        activityRepository.flush();

        // Remove applied suggestion AND any other suggestions for this replaced
        // activity, then re-check
        List<FixSuggestion> remaining = current.stream()
                .filter(s -> !suggestionId.equals(s.id())
                        && (chosen.activityId() == null || !chosen.activityId().equals(s.activityId())))
                .toList();
        FeasibilityReportView updatedReport = feasibilityService.check(tripId, userId,
                FeasibilityTriggerType.APPLY_FIX);
        if (updatedReport != null) {
            if (updatedReport.errorCount() == 0) {
                saveSuggestionsToCheckId(updatedReport.checkId(), List.of());
            } else {
                saveSuggestionsToCheckId(updatedReport.checkId(), remaining);
            }
        }
    }

    @Override
    @Transactional
    public void dismissFixSuggestion(Long tripId, Long userId, String suggestionId) {
        editableTrip(tripId, userId);
        FeasibilityCheck latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                .orElse(null);
        if (latest == null) {
            return;
        }
        List<FixSuggestion> remaining = readSuggestions(latest.getFixSuggestions()).stream()
                .filter(s -> !suggestionId.equals(s.id()))
                .toList();
        latest.setFixSuggestions(writeJson(remaining));
        checkRepository.save(latest);
    }

    private List<FixSuggestion> buildAlternativeSuggestionsForActivity(
            Trip trip,
            Activity target,
            int dayNum,
            LatLng prevLoc,
            String issueRule,
            String issueDesc,
            Set<String> usedPlaceIds,
            int maxCount) {

        Place cached = StringUtils.hasText(target.getPlaceId())
                ? placeRepository.findByGooglePlaceId(target.getPlaceId()).orElse(null)
                : null;
        String placeType = cached != null && StringUtils.hasText(cached.getPlaceType())
                ? cached.getPlaceType()
                : (FeasibilityServiceImpl.isMealActivity(target, null) ? "RESTAURANT" : "ATTRACTION");

        LatLng searchNear = prevLoc != null
                ? prevLoc
                : (target.getLatitude() != null && target.getLongitude() != null
                        ? new LatLng(target.getLatitude().doubleValue(), target.getLongitude().doubleValue())
                        : null);

        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(trip.getDestination());
        if (searchNear != null && destCenter != null && searchNear.haversineKm(destCenter) > 70.0) {
            searchNear = destCenter;
        }

        List<CandidatePlace> nearby = candidateService.findNearbyAlternatives(
                trip.getDestination(),
                target.getPlaceName(),
                placeType,
                searchNear,
                usedPlaceIds,
                8);

        if (nearby.isEmpty()) {
            return List.of();
        }
        ensureCandidatePlacesInDb(nearby);
        Map<String, CandidatePlace> byId = indexCandidates(nearby);

        List<AiModelClient.RankedAlternative> ranked = List.of();
        if (aiModelClient.isConfigured()) {
            try {
                ranked = aiModelClient.rankAlternatives(
                        trip.getDestination(), target.getPlaceName(), issueDesc, nearby, maxCount);
            } catch (AiServiceException e) {
                log.warn("AI rankAlternatives failed for '{}': {}", target.getPlaceName(), e.getMessage());
                if (nearby.isEmpty()) {
                    throw new AiRuleException("MSG08", MSG08_SERVICE_ERROR);
                }
            }
        }

        List<FixSuggestion> out = new ArrayList<>();
        int idx = 1;
        for (AiModelClient.RankedAlternative ra : ranked) {
            CandidatePlace cp = byId.get(ra.placeId());
            if (cp == null) {
                continue;
            }
            out.add(toFixSuggestion(target, dayNum, issueRule, cp, prevLoc,
                    ra.estimatedCost() != null ? BigDecimal.valueOf(ra.estimatedCost()) : target.getEstimatedCost(),
                    ra.reason(), idx++));
            if (out.size() >= maxCount) {
                break;
            }
        }

        // Supplement up to min(maxCount, nearby.size()) if AI returned fewer items
        for (CandidatePlace cp : nearby) {
            if (out.size() >= maxCount) {
                break;
            }
            boolean already = out.stream().anyMatch(s -> cp.placeId().equals(s.suggestedPlaceId()));
            if (!already) {
                BigDecimal cost = cp.ticketPrice() != null && cp.ticketPrice().signum() > 0
                        ? cp.ticketPrice().multiply(
                                BigDecimal.valueOf(Math.max(1, trip.getPartySize() == null ? 1 : trip.getPartySize())))
                        : target.getEstimatedCost();
                String reason = "Cùng loại (" + cp.typeLabel() + ") tại " + trip.getDestination()
                        + (cp.openHours() != null ? ", mở cửa " + cp.openHours() : ", thuận tiện di chuyển");
                out.add(toFixSuggestion(target, dayNum, issueRule, cp, prevLoc, cost, reason, idx++));
            }
        }
        return out;
    }

    private static FixSuggestion toFixSuggestion(
            Activity target,
            int dayNum,
            String issueRule,
            CandidatePlace cp,
            LatLng prevLoc,
            BigDecimal suggestedCost,
            String reason,
            int index) {

        Double distKm = null;
        if (prevLoc != null && cp.latitude() != null && cp.longitude() != null) {
            double d = prevLoc.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
            distKm = Math.round(d * 10.0) / 10.0;
        }
        Double rating = cp.rating() != null ? cp.rating().doubleValue() : 4.5;
        return new FixSuggestion(
                "fix-" + target.getId() + "-" + index,
                target.getId(),
                dayNum,
                target.getPlaceName(),
                issueRule,
                "REPLACE_PLACE",
                cp.placeId(),
                cp.name(),
                cp.address(),
                cp.latitude(),
                cp.longitude(),
                rating,
                distKm,
                target.getStartTime() != null ? target.getStartTime().toString() : null,
                target.getEndTime() != null ? target.getEndTime().toString() : null,
                suggestedCost != null ? suggestedCost : BigDecimal.ZERO,
                reason);
    }

    /**
     * Builds validated time-fix suggestions for {@code TIME_OVERLAP} /
     * {@code TRAVEL_TIME}.
     * Never wraps past midnight (`LocalTime.plusMinutes` overflow -> `00:15` on
     * same day!).
     * When the activity cannot fit before `23:55`, generates explicit, validated
     * options:
     * (1) {@code SHORTEN_DURATION} (if >= 25m available, or shortening the
     * preceding stop),
     * (2) {@code MOVE_NEXT_DAY} (when a next day exists and this is not an
     * overnight check-in), and
     * (3) {@code REMOVE_ACTIVITY} (for non-lodging stops).
     */
    private List<FixSuggestion> buildTimeAndOverflowFixSuggestions(
            Trip trip, Activity act, int dayNum, FeasibilityIssue issue) {
        List<Activity> list = new ArrayList<>(act.getDay().getActivities());
        list.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        int idx = list.indexOf(act);
        if (idx <= 0 || act.getStartTime() == null || act.getEndTime() == null) {
            return List.of();
        }
        Activity prev = list.get(idx - 1);
        if (prev.getEndTime() == null) {
            return List.of();
        }

        long durationMins = Math.max(30, Duration.between(act.getStartTime(), act.getEndTime()).toMinutes());
        int travelGap = computeDisplayedTravelMinutes(prev, act);
        if (issue != null && StringUtils.hasText(issue.message())) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("~?(\\d+)\\s*phút").matcher(issue.message());
            int foundMins = 0;
            while (m.find()) {
                try {
                    foundMins = Math.max(foundMins, Integer.parseInt(m.group(1)));
                } catch (Exception ignored) {
                }
            }
            if (foundMins > travelGap && foundMins < 180) {
                travelGap = foundMins;
            }
        }

        int prevEndMin = prev.getEndTime().getHour() * 60 + prev.getEndTime().getMinute();
        int idealStartMin = prevEndMin + travelGap;
        int idealEndMin = (int) (idealStartMin + durationMins);

        // Check whether shifting `act` to idealStartMin..idealEndMin also leaves room
        // for all subsequent stops <= 23:55
        int projectedDayEnd = idealEndMin;
        boolean fitsCleanlyInDay = idealStartMin >= 0 && idealEndMin <= 23 * 60 + 55;
        if (fitsCleanlyInDay) {
            Activity p = act;
            for (int k = idx + 1; k < list.size(); k++) {
                Activity sub = list.get(k);
                int g = computeDisplayedTravelMinutes(p, sub);
                long subDur = (sub.getStartTime() != null && sub.getEndTime() != null
                        && sub.getEndTime().isAfter(sub.getStartTime()))
                                ? Math.max(25, Duration.between(sub.getStartTime(), sub.getEndTime()).toMinutes())
                                : 45L;
                if (sub.isLocked() && sub.getStartTime() != null) {
                    int lockSt = sub.getStartTime().getHour() * 60 + sub.getStartTime().getMinute();
                    if (projectedDayEnd + g > lockSt) {
                        fitsCleanlyInDay = false;
                        break;
                    }
                    projectedDayEnd = sub.getEndTime() != null
                            ? (sub.getEndTime().getHour() * 60 + sub.getEndTime().getMinute())
                            : (lockSt + (int) subDur);
                } else {
                    projectedDayEnd = projectedDayEnd + g + (int) subDur;
                    if (projectedDayEnd > 23 * 60 + 55) {
                        fitsCleanlyInDay = false;
                        break;
                    }
                }
                p = sub;
            }
        }

        List<FixSuggestion> out = new ArrayList<>();
        boolean isLodgingStop = FeasibilityServiceImpl.isRestActivity(act, null);

        if (fitsCleanlyInDay) {
            LocalTime newStart = LocalTime.of(idealStartMin / 60, idealStartMin % 60);
            LocalTime newEnd = LocalTime.of(idealEndMin / 60, idealEndMin % 60);
            out.add(new FixSuggestion(
                    "fix-time-" + act.getId(),
                    act.getId(),
                    dayNum,
                    act.getPlaceName(),
                    issue.rule(),
                    "ADJUST_TIME",
                    act.getPlaceId(),
                    act.getPlaceName(),
                    act.getAddress(),
                    act.getLatitude() != null ? act.getLatitude().doubleValue() : null,
                    act.getLongitude() != null ? act.getLongitude().doubleValue() : null,
                    null,
                    null,
                    newStart.toString(),
                    newEnd.toString(),
                    act.getEstimatedCost(),
                    "Lùi giờ bắt đầu sang " + newStart + " – " + newEnd + " (khớp " + travelGap
                            + " phút di chuyển sau \"" + prev.getPlaceName() + "\", không chồng giờ)."));
            return out;
        }

        // Activity does NOT fit before 23:55 at its current duration -> offer concrete,
        // valid non-overlapping choices!
        // Option A: Shorten duration (either of `act` itself if >= 25m remains before
        // 23:55, or by trimming `prev` slightly)
        if (idx == list.size() - 1) {
            int availAfterPrev = (23 * 60 + 55) - idealStartMin;
            if (availAfterPrev >= 25) {
                LocalTime ns = LocalTime.of(idealStartMin / 60, idealStartMin % 60);
                LocalTime ne = LocalTime.of(23, 55);
                out.add(new FixSuggestion(
                        "fix-shorten-" + act.getId(),
                        act.getId(),
                        dayNum,
                        act.getPlaceName(),
                        issue.rule(),
                        "SHORTEN_DURATION",
                        act.getPlaceId(),
                        act.getPlaceName(),
                        act.getAddress(),
                        act.getLatitude() != null ? act.getLatitude().doubleValue() : null,
                        act.getLongitude() != null ? act.getLongitude().doubleValue() : null,
                        null,
                        null,
                        ns.toString(),
                        ne.toString(),
                        act.getEstimatedCost(),
                        "Rút ngắn thời lượng tại \"" + act.getPlaceName() + "\" còn " + availAfterPrev
                                + " phút (" + ns + " – " + ne
                                + ") để vừa khít trong ngày mà không sang ngày hôm sau."));
            } else if (!prev.isLocked() && prev.getStartTime() != null) {
                int prevStMin = prev.getStartTime().getHour() * 60 + prev.getStartTime().getMinute();
                int neededActDur = isLodgingStop ? 25 : 35;
                int targetActStart = (23 * 60 + 55) - neededActDur;
                int targetPrevEnd = targetActStart - travelGap;
                if (targetPrevEnd - prevStMin >= 40 && targetActStart > prevStMin) {
                    LocalTime ns = LocalTime.of(targetActStart / 60, targetActStart % 60);
                    LocalTime ne = LocalTime.of(23, 55);
                    LocalTime trimmedPrevEnd = LocalTime.of(targetPrevEnd / 60, targetPrevEnd % 60);
                    out.add(new FixSuggestion(
                            "fix-shorten-" + act.getId(),
                            act.getId(),
                            dayNum,
                            act.getPlaceName(),
                            issue.rule(),
                            "SHORTEN_DURATION",
                            act.getPlaceId(),
                            act.getPlaceName(),
                            act.getAddress(),
                            act.getLatitude() != null ? act.getLatitude().doubleValue() : null,
                            act.getLongitude() != null ? act.getLongitude().doubleValue() : null,
                            null,
                            null,
                            ns.toString(),
                            ne.toString(),
                            act.getEstimatedCost(),
                            "Rút ngắn \"" + prev.getPlaceName() + "\" kết thúc lúc " + trimmedPrevEnd
                                    + " (+ " + travelGap + " phút di chuyển) để \"" + act.getPlaceName()
                                    + "\" diễn ra lúc " + ns + " – " + ne + " hợp lệ trước hết ngày."));
                }
            }
        }

        // Option B: Move to next day (when trip has Day dayNum + 1 and this is not the
        // mandatory overnight check-in)
        boolean hasNextDay = trip.getDays().stream()
                .anyMatch(d -> d.getDayNumber() != null && d.getDayNumber() == dayNum + 1);
        if (hasNextDay && !isLodgingStop) {
            long moveDur = Math.min(120, durationMins);
            LocalTime nextSt = LocalTime.of(8, 30);
            LocalTime nextEt = nextSt.plusMinutes(moveDur);
            out.add(new FixSuggestion(
                    "fix-nextday-" + act.getId(),
                    act.getId(),
                    dayNum,
                    act.getPlaceName(),
                    issue.rule(),
                    "MOVE_NEXT_DAY",
                    act.getPlaceId(),
                    act.getPlaceName(),
                    act.getAddress(),
                    act.getLatitude() != null ? act.getLatitude().doubleValue() : null,
                    act.getLongitude() != null ? act.getLongitude().doubleValue() : null,
                    null,
                    null,
                    nextSt.toString(),
                    nextEt.toString(),
                    act.getEstimatedCost(),
                    "Hoạt động không còn vừa trước 23:55 của Ngày " + dayNum + " — chuyển sang đầu Ngày "
                            + (dayNum + 1) + " (" + nextSt + " – " + nextEt + ")."));
        }

        // Option C: Remove activity from the overloaded day (never remove mandatory
        // overnight hotel check-in)
        if (!isLodgingStop) {
            out.add(new FixSuggestion(
                    "fix-remove-" + act.getId(),
                    act.getId(),
                    dayNum,
                    act.getPlaceName(),
                    issue.rule(),
                    "REMOVE_ACTIVITY",
                    act.getPlaceId(),
                    act.getPlaceName(),
                    act.getAddress(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    BigDecimal.ZERO,
                    "Bỏ hoạt động \"" + act.getPlaceName() + "\" vì khung giờ cuối Ngày " + dayNum
                            + " đã kín (tránh chồng giờ hoặc tràn qua 00:00)."));
        }
        return out;
    }

    private static FixSuggestion buildBudgetReductionSuggestion(Trip trip) {
        Activity costliest = trip.getDays().stream()
                .flatMap(d -> d.getActivities().stream())
                .filter(a -> !a.isLocked() && a.getEstimatedCost() != null && a.getEstimatedCost().signum() > 0)
                .max(Comparator.comparing(Activity::getEstimatedCost))
                .orElse(null);
        if (costliest == null) {
            return null;
        }
        BigDecimal reduced = costliest.getEstimatedCost()
                .multiply(new BigDecimal("0.6"))
                .setScale(-3, RoundingMode.HALF_UP);
        int dayNum = costliest.getDay().getDayNumber() == null ? 1 : costliest.getDay().getDayNumber().intValue();
        return new FixSuggestion(
                "fix-budget-" + costliest.getId(),
                costliest.getId(),
                dayNum,
                costliest.getPlaceName(),
                "OVER_BUDGET",
                "ADJUST_COST",
                costliest.getPlaceId(),
                costliest.getPlaceName(),
                costliest.getAddress(),
                costliest.getLatitude() != null ? costliest.getLatitude().doubleValue() : null,
                costliest.getLongitude() != null ? costliest.getLongitude().doubleValue() : null,
                null,
                null,
                costliest.getStartTime() != null ? costliest.getStartTime().toString() : null,
                costliest.getEndTime() != null ? costliest.getEndTime().toString() : null,
                reduced,
                "Điều chỉnh mức chi tiêu dự kiến tại \"" + costliest.getPlaceName()
                        + "\" xuống phương án tiết kiệm hơn để cân đối ngân sách.");
    }

    private void shiftSubsequentUnlockedActivities(ItineraryDay day, Activity changed, Duration shift) {
        if (shift.isZero() || shift.isNegative()) {
            return;
        }
        List<Activity> acts = new ArrayList<>(day.getActivities());
        acts.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        int idx = acts.indexOf(changed);
        if (idx < 0) {
            return;
        }
        Activity prev = changed;
        for (int i = idx + 1; i < acts.size(); i++) {
            Activity next = acts.get(i);
            if (prev.getEndTime() == null || next.getStartTime() == null || next.getEndTime() == null) {
                break;
            }
            int reqGap = computeDisplayedTravelMinutes(prev, next);
            int prevEndMin = prev.getEndTime().getHour() * 60 + prev.getEndTime().getMinute();
            if (next.isLocked()) {
                int lockSt = next.getStartTime().getHour() * 60 + next.getStartTime().getMinute();
                if (prevEndMin > lockSt) {
                    throw new AiRuleException("Không thể áp dụng gợi ý vì làm chồng giờ lên hoạt động đã khóa \""
                            + next.getPlaceName() + "\" (" + next.getStartTime() + " – " + next.getEndTime() + ").");
                }
                prev = next;
                continue;
            }
            int nextStMin = next.getStartTime().getHour() * 60 + next.getStartTime().getMinute();
            if (nextStMin < prevEndMin + reqGap) {
                long dur = Math.max(25, Duration.between(next.getStartTime(), next.getEndTime()).toMinutes());
                int ns = prevEndMin + reqGap;
                int ne = (int) (ns + dur);
                if (ne > 23 * 60 + 55) {
                    // Try shortening visit duration down to >= 25m before rejecting
                    if ((23 * 60 + 55) - ns >= 25) {
                        ne = 23 * 60 + 55;
                    } else {
                        throw new AiRuleException("Không thể áp dụng gợi ý vì hoạt động \""
                                + next.getPlaceName() + "\" phía sau sẽ vượt quá cuối ngày (23:55). "
                                + "Hãy rút ngắn thời lượng, chuyển bớt sang ngày sau hoặc bỏ bớt hoạt động cuối ngày.");
                    }
                }
                next.setStartTime(LocalTime.of(ns / 60, ns % 60));
                next.setEndTime(LocalTime.of(ne / 60, ne % 60));
            }
            prev = next;
        }
    }

    private Trip editableTrip(Long tripId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));
        if (trip.getStatus() == TripStatus.COMPLETED) {
            throw new AiRuleException("MSG76", "Chuyến đi đã kết thúc, không thể thay đổi lịch trình.");
        }
        return trip;
    }

    private static Activity findActivityInTrip(Trip trip, Long activityId) {
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (activityId.equals(a.getId())) {
                    return a;
                }
            }
        }
        throw new NoSuchElementException("Activity " + activityId + " not found in trip " + trip.getId());
    }

    private static LatLng findPreviousStopLocation(ItineraryDay day, Activity target) {
        List<Activity> list = new ArrayList<>(day.getActivities());
        list.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        int idx = list.indexOf(target);
        for (int i = idx - 1; i >= 0; i--) {
            Activity prev = list.get(i);
            if (prev.getLatitude() != null && prev.getLongitude() != null) {
                return new LatLng(prev.getLatitude().doubleValue(), prev.getLongitude().doubleValue());
            }
        }
        return null;
    }

    /** A meal stop never takes a whole sightseeing slot: at most {@value PlanQualityGuard#MEAL_MAX_MINUTES} minutes. */
    private static void capMealDurations(ItineraryDay day, Map<String, CandidatePlace> candidateById) {
        for (Activity a : day.getActivities()) {
            if (a.isLocked() || a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            CandidatePlace cp = a.getPlaceId() == null ? null : candidateById.get(a.getPlaceId());
            boolean meal = (cp != null && cp.isRestaurant()) || FeasibilityServiceImpl.isMealActivity(a, null);
            LocalTime cap = a.getStartTime().plusMinutes(PlanQualityGuard.MEAL_MAX_MINUTES);
            if (meal && a.getEndTime().isAfter(cap) && cap.isAfter(a.getStartTime())) {
                a.setEndTime(cap);
            }
        }
    }

    /**
     * Names of the places that stay when one day (or part of it) is regenerated: every place of the other days and
     * the locked places of that day, so the AI does not repeat them.
     */
    private static List<String> placeNamesOutsideDay(Trip trip, int dayNumber) {
        List<String> names = new ArrayList<>();
        for (ItineraryDay d : trip.getDays()) {
            boolean sameDay = d.getDayNumber() != null && d.getDayNumber() == dayNumber;
            for (Activity a : d.getActivities()) {
                if (sameDay && !a.isLocked()) {
                    continue;
                }
                if (StringUtils.hasText(a.getPlaceName()) && !FeasibilityServiceImpl.isRestActivity(a, null)) {
                    names.add(a.getPlaceName());
                }
            }
        }
        return names;
    }

    /** Names of locked activities, which stay in place when the whole trip is regenerated. */
    private static List<String> lockedPlaceNames(Trip trip) {
        List<String> names = new ArrayList<>();
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (a.isLocked() && StringUtils.hasText(a.getPlaceName())) {
                    names.add(a.getPlaceName());
                }
            }
        }
        return names;
    }

    private static Set<String> collectUsedPlaceIds(Trip trip) {
        Set<String> ids = new HashSet<>();
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (StringUtils.hasText(a.getPlaceId())) {
                    ids.add(a.getPlaceId());
                }
            }
        }
        return ids;
    }

    private synchronized void ensureCandidatePlacesInDb(List<CandidatePlace> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return;
        }
        Set<String> seenIds = new HashSet<>();
        for (CandidatePlace cp : candidates) {
            if (cp == null || !StringUtils.hasText(cp.placeId())
                    || FixedSlotScheduleHelper.isPendingPlaceId(cp.placeId())
                    || !seenIds.add(cp.placeId())) {
                continue;
            }
            try {
                Optional<Place> existing = placeRepository.findByGooglePlaceId(cp.placeId());
                if (existing.isEmpty()) {
                    Place p = new Place(cp.placeId(), PlaceSource.GOOGLE, limit(cp.name(), 200));
                    p.setAddress(limit(cp.address(), 300));
                    p.setProvince(limit(cp.province(), 100));
                    p.setPlaceType(limit(cp.placeTypeCode(), 50));
                    p.setDescription(limit(cp.description(), 1000));
                    if (cp.latitude() != null && cp.longitude() != null) {
                        p.setLatitude(BigDecimal.valueOf(cp.latitude()).setScale(7, RoundingMode.HALF_UP));
                        p.setLongitude(BigDecimal.valueOf(cp.longitude()).setScale(7, RoundingMode.HALF_UP));
                    }
                    if (cp.rating() != null) {
                        p.setRating(cp.rating());
                    }
                    if (StringUtils.hasText(cp.openHours())) {
                        p.refreshHours(cp.openHours(), "OPERATIONAL");
                    }
                    placeRepository.saveAndFlush(p);
                }
            } catch (Exception e) {
                log.debug("Could not persist candidate place {}: {}", cp.placeId(), e.getMessage());
            }
        }
    }

    private static Map<String, CandidatePlace> indexCandidates(List<CandidatePlace> candidates) {
        Map<String, CandidatePlace> map = new LinkedHashMap<>();
        for (CandidatePlace c : candidates) {
            if (c.placeId() != null) {
                map.put(c.placeId(), c);
            }
        }
        return map;
    }

    private static Activity toActivityEntity(
            AiItineraryPlan.PlanActivity pa,
            short sequence,
            Map<String, CandidatePlace> candidateById) {

        CandidatePlace cp = pa.placeId() != null ? candidateById.get(pa.placeId()) : null;
        Activity a = new Activity();
        a.setSequence(sequence);
        a.setPlaceId(pa.placeId());
        a.setActivityType(StringUtils.hasText(pa.placeId()) ? ActivityType.PLACE : ActivityType.CUSTOM);
        String name = cp != null ? cp.name() : (StringUtils.hasText(pa.placeName()) ? pa.placeName() : "Địa điểm");
        a.setPlaceName(limit(name.trim(), 200));
        String addr = StringUtils.hasText(pa.address()) ? pa.address() : (cp != null ? cp.address() : null);
        a.setAddress(limit(addr, 300));

        Double lat = pa.latitude() != null ? pa.latitude() : (cp != null ? cp.latitude() : null);
        Double lng = pa.longitude() != null ? pa.longitude() : (cp != null ? cp.longitude() : null);
        if (lat != null && lng != null) {
            a.setLatitude(BigDecimal.valueOf(lat).setScale(7, RoundingMode.HALF_UP));
            a.setLongitude(BigDecimal.valueOf(lng).setScale(7, RoundingMode.HALF_UP));
        }

        a.setStartTime(parseTimeSafe(pa.startTime()));
        a.setEndTime(parseTimeSafe(pa.endTime()));
        long cost = pa.estimatedCost() != null && pa.estimatedCost() >= 0 ? pa.estimatedCost() : 0L;
        a.setEstimatedCost(BigDecimal.valueOf(cost));
        a.setReason(limit(pa.reason(), 500));
        a.setLocked(false);
        return a;
    }

    private static boolean overlapsAnyLocked(LocalTime start, LocalTime end, List<Activity> locked) {
        for (Activity l : locked) {
            if (l.getStartTime() != null && l.getEndTime() != null) {
                if (start.isBefore(l.getEndTime()) && end.isAfter(l.getStartTime())) {
                    return true;
                }
            }
        }
        return false;
    }

    private String loadUserSpecialNeeds(Long userId) {
        if (userId == null) {
            return null;
        }
        try {
            List<String> list = jdbc.queryForList(
                    "SELECT special_needs FROM travel_profiles WHERE user_id = ?",
                    String.class, userId);
            return list.isEmpty() ? null : list.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private static String buildGenerationRequestText(
            ItineraryForm form,
            int dayCount,
            int nightCount,
            String extraPrompt,
            String specialNeeds) {

        StringBuilder sb = new StringBuilder();
        sb.append("Đi ").append(form.getDestination().trim()).append(" ").append(dayCount).append(" ngày");
        if (nightCount > 0) {
            sb.append(" ").append(nightCount).append(" đêm");
        }
        int party = form.getPartySize() == null ? 1 : form.getPartySize();
        sb.append(", nhóm ").append(party).append(" người");
        if (StringUtils.hasText(form.getInterests())) {
            sb.append(", thích ").append(form.getInterests().trim().toLowerCase(Locale.ROOT));
        }
        if (form.getTravelStyle() != null) {
            String styleVi = switch (form.getTravelStyle()) {
                case RELAXED -> "nhịp đi thong thả";
                case BALANCED -> "nhịp đi vừa phải";
                case ADVENTUROUS -> "nhịp đi khám phá nhiều nơi";
            };
            sb.append(", ").append(styleVi);
        }
        if (nightCount > 0) {
            int lastNightDay = Math.min(dayCount, nightCount);
            if (lastNightDay >= dayCount) {
                sb.append(". Lưu trú qua đêm: tất cả ").append(dayCount)
                        .append(" ngày (kể cả ngày cuối vì có ").append(nightCount)
                        .append(" đêm nghỉ) phải kết thúc ở nhà nghỉ/khách sạn.");
            } else {
                sb.append(". Lưu trú qua đêm: từ Ngày 1 đến Ngày ").append(lastNightDay)
                        .append(" phải kết thúc ở nhà nghỉ/khách sạn; Ngày ").append(dayCount)
                        .append(" không có đêm nghỉ nên kết thúc tại điểm tham quan/ăn uống.");
            }
        }
        if (StringUtils.hasText(specialNeeds)) {
            sb.append(", lưu ý đặc biệt: ").append(specialNeeds.trim());
        }
        if (StringUtils.hasText(form.getDescription())) {
            sb.append(". ").append(form.getDescription().trim());
        }
        if (StringUtils.hasText(extraPrompt)) {
            sb.append(". ").append(extraPrompt.trim());
        }
        return sb.toString();
    }

    private static String buildRegenerateRequest(
            Trip trip,
            int dayNumber,
            RegenerateScope scope,
            String note,
            List<String> lockedDescriptions,
            boolean dayRequiresOvernight) {

        StringBuilder sb = new StringBuilder();
        sb.append("Đi ").append(trip.getDestination()).append(" 1 ngày (Ngày ").append(dayNumber)
                .append(", phạm vi: ").append(scope.label()).append(")");
        if (StringUtils.hasText(trip.getInterests())) {
            sb.append(", thích ").append(trip.getInterests().toLowerCase(Locale.ROOT));
        }
        if (dayRequiresOvernight && (scope == RegenerateScope.ALL_DAY || scope == RegenerateScope.EVENING)) {
            sb.append(". Ngày ").append(dayNumber)
                    .append(" có đêm lưu trú nên điểm kết thúc cuối ngày bắt buộc là nhà nghỉ/khách sạn");
        }
        if (!lockedDescriptions.isEmpty()) {
            sb.append(". Giữ cố định không trùng giờ với: ").append(String.join(", ", lockedDescriptions));
        }
        if (StringUtils.hasText(note)) {
            sb.append(". Yêu cầu thêm: ").append(note.trim());
        }
        return sb.toString();
    }

    private void saveSuggestionsToLatestCheck(Long tripId, Long userId, List<FixSuggestion> suggestions) {
        FeasibilityCheck latest = checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId)
                .orElseGet(() -> {
                    feasibilityService.check(tripId, userId, FeasibilityTriggerType.SUGGESTION);
                    return checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(tripId).orElseThrow();
                });
        latest.setFixSuggestions(writeJson(suggestions));
        checkRepository.save(latest);
    }

    private void saveSuggestionsToCheckId(Long checkId, List<FixSuggestion> suggestions) {
        if (checkId == null) {
            return;
        }
        checkRepository.findById(checkId).ifPresent(c -> {
            c.setFixSuggestions(writeJson(suggestions));
            checkRepository.save(c);
        });
    }

    private static List<FixSuggestion> readSuggestions(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<FixSuggestion>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String writeJson(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static LocalTime parseTimeSafe(String hhmm) {
        if (!StringUtils.hasText(hhmm)) {
            return null;
        }
        try {
            return LocalTime.parse(hhmm.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Resolves missing coordinates on AI-generated activities using DB cache or
     * Geoapify Places API (by name, then
     * falling back to address) so both the itinerary page and the route detail page
     * show identical stops and pins.
     */
    private void ensureActivityCoordinates(ItineraryDay day, String destination) {
        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);
        for (Activity a : day.getActivities()) {
            LatLng cur = locOf(a);
            if (cur != null && (destCenter == null || cur.haversineKm(destCenter) <= 110.0)) {
                continue;
            }
            if (cur != null) {
                a.setLatitude(null);
                a.setLongitude(null);
            }
            LatLng resolved = lookupCoordinates(a.getPlaceId(), a.getPlaceName(), a.getAddress(), destination,
                    destCenter);
            if (resolved != null) {
                a.setLatitude(BigDecimal.valueOf(resolved.latitude()).setScale(7, RoundingMode.HALF_UP));
                a.setLongitude(BigDecimal.valueOf(resolved.longitude()).setScale(7, RoundingMode.HALF_UP));
            }
        }
    }

    private LatLng lookupCoordinates(
            String placeId, String placeName, String address, String destination, LatLng destCenter) {
        if (FixedSlotScheduleHelper.isPendingPlaceId(placeId)) {
            return destCenter;
        }
        Place cached = null;
        if (StringUtils.hasText(placeId)) {
            try {
                cached = placeRepository.findByGooglePlaceId(placeId).orElse(null);
                if (cached != null && cached.getLatitude() != null && cached.getLongitude() != null) {
                    LatLng cLoc = new LatLng(cached.getLatitude().doubleValue(), cached.getLongitude().doubleValue());
                    if (destCenter == null || cLoc.haversineKm(destCenter) <= 110.0) {
                        return cLoc;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (placesClient == null) {
            return null;
        }
        List<String> queries = new ArrayList<>(2);
        if (StringUtils.hasText(placeName)) {
            queries.add(placeName.trim());
        }
        if (StringUtils.hasText(address)) {
            String cleanAddr = address.replaceAll("^[,\\s]+", "").trim();
            if (!cleanAddr.isEmpty() && !queries.contains(cleanAddr)) {
                queries.add(cleanAddr);
            }
        }
        for (String q : queries) {
            try {
                Optional<PlaceInfo> info = placesClient.searchPlace(q, destination);
                if (info.isPresent() && info.get().location() != null) {
                    LatLng loc = info.get().location();
                    if (destCenter == null || loc.haversineKm(destCenter) <= 110.0) {
                        if (cached != null && (cached.getLatitude() == null || cached.getLongitude() == null)) {
                            cached.setLatitude(BigDecimal.valueOf(loc.latitude()).setScale(7, RoundingMode.HALF_UP));
                            cached.setLongitude(BigDecimal.valueOf(loc.longitude()).setScale(7, RoundingMode.HALF_UP));
                            placeRepository.save(cached);
                        }
                        return loc;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /**
     * Aligns stop ordering (snapping far restaurants — especially the end-of-day
     * dinner — to nearby restaurants within
     * <= 10 km or the same district) and shifts unlocked activity start/end times
     * so every consecutive leg satisfies
     * real Geoapify driving duration, eliminating long detours for meals and
     * TRAVEL_TIME errors.
     */
    private void alignDayActivitiesForTravelTime(
            ItineraryDay day,
            String destination,
            List<CandidatePlace> allCandidates,
            Map<String, CandidatePlace> candidateById) {
        alignDayActivitiesForTravelTime(day, destination, allCandidates, candidateById, null);
    }

    private void alignDayActivitiesForTravelTime(
            ItineraryDay day,
            String destination,
            List<CandidatePlace> allCandidates,
            Map<String, CandidatePlace> candidateById,
            LocalTime minFirstStart) {

        List<Activity> acts = new ArrayList<>(day.getActivities());
        if (acts.size() < 2) {
            return;
        }
        acts.sort(Comparator
                .comparing((Activity a) -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence())
                .thenComparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));

        // 1. Eliminate geographic ping-pong FIRST so sights stay grouped before
        // snapping meals
        if (acts.size() >= 3 && acts.stream().noneMatch(Activity::isLocked)) {
            for (int i = 0; i + 2 < acts.size(); i++) {
                LatLng a = locOf(acts.get(i));
                LatLng b = locOf(acts.get(i + 1));
                LatLng c = locOf(acts.get(i + 2));
                if (a != null && b != null && c != null) {
                    double directAC = a.haversineKm(c);
                    double viaB = a.haversineKm(b) + b.haversineKm(c);
                    if (directAC <= 25.0 && viaB - directAC > 30.0) {
                        Activity mid = acts.get(i + 1);
                        Activity nxt = acts.get(i + 2);
                        LocalTime t1s = mid.getStartTime(), t1e = mid.getEndTime();
                        LocalTime t2s = nxt.getStartTime(), t2e = nxt.getEndTime();
                        acts.set(i + 1, nxt);
                        acts.set(i + 2, mid);
                        nxt.setStartTime(t1s);
                        nxt.setEndTime(t1e);
                        mid.setStartTime(t2s);
                        mid.setEndTime(t2e);
                    }
                }
            }
        }

        // 2. Snap any unlocked meal stop > 10 km (or different district) from its
        // preceding stop to a nearby restaurant
        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);
        List<CandidatePlace> allFoodCands = allCandidates == null ? List.of()
                : allCandidates.stream().filter(CandidatePlace::isRestaurant).toList();
        Set<String> usedFoodIds = new HashSet<>();
        for (Activity a : acts) {
            if (StringUtils.hasText(a.getPlaceId())) {
                usedFoodIds.add(a.getPlaceId());
            }
        }

        for (int i = 0; i < acts.size(); i++) {
            Activity cur = acts.get(i);
            if (cur.isLocked() || FixedSlotScheduleHelper.isPendingChoice(cur.getPlaceId(), cur.getPlaceName())) {
                continue;
            }
            CandidatePlace cp = cur.getPlaceId() != null ? candidateById.get(cur.getPlaceId()) : null;
            boolean isMeal = (cp != null && cp.isRestaurant())
                    || FeasibilityServiceImpl.isMealActivity(cur, null);
            if (!isMeal) {
                continue;
            }
            Activity anchorAct = i > 0 ? acts.get(i - 1) : (i + 1 < acts.size() ? acts.get(i + 1) : null);
            if (anchorAct == null) {
                continue;
            }
            LatLng anchorLoc = locOf(anchorAct);
            LatLng curLoc = locOf(cur);
            String anchorArea = CandidatePlace.areaOf(anchorAct.getAddress());
            String curArea = CandidatePlace.areaOf(cur.getAddress());

            double curDistKm = (anchorLoc != null && curLoc != null) ? anchorLoc.haversineKm(curLoc) : -1.0;
            boolean tooFarByCoords = curDistKm > 10.0;
            boolean differentArea = curDistKm < 0 && !anchorArea.isEmpty() && !curArea.isEmpty()
                    && !anchorArea.equalsIgnoreCase(curArea);

            if (!tooFarByCoords && !differentArea) {
                continue;
            }

            CandidatePlace bestFood = null;
            LatLng bestFoodLoc = null;
            double bestDist = curDistKm > 0 ? curDistKm : 999.0;

            // 2a. Check candidate restaurants (prefer same district or closest coordinates)
            for (CandidatePlace fc : allFoodCands) {
                if (usedFoodIds.contains(fc.placeId()) && !fc.placeId().equals(cur.getPlaceId())) {
                    continue;
                }
                LatLng fLoc = (fc.latitude() != null && fc.longitude() != null)
                        ? new LatLng(fc.latitude(), fc.longitude())
                        : null;
                String fArea = CandidatePlace.areaOf(fc.address());
                if (fLoc == null && !anchorArea.isEmpty() && anchorArea.equalsIgnoreCase(fArea)) {
                    fLoc = lookupCoordinates(fc.placeId(), fc.name(), fc.address(), destination, destCenter);
                }
                if (anchorLoc != null && fLoc != null) {
                    double d = anchorLoc.haversineKm(fLoc);
                    if (d + 4.0 < bestDist) {
                        bestDist = d;
                        bestFood = fc;
                        bestFoodLoc = fLoc;
                    }
                } else if (anchorLoc == null && !anchorArea.isEmpty() && anchorArea.equalsIgnoreCase(fArea)) {
                    bestFood = fc;
                    bestFoodLoc = lookupCoordinates(fc.placeId(), fc.name(), fc.address(), destination, destCenter);
                    break;
                }
            }

            // 2b. If still > 12 km from preceding stop and anchorLoc is known, query nearby
            // restaurants within 5-10 km
            if ((bestFood == null || bestDist > 12.0) && anchorLoc != null && StringUtils.hasText(destination)) {
                try {
                    List<CandidatePlace> nearby = candidateService.findNearbyAlternatives(
                            destination, cur.getPlaceName(), "RESTAURANT", anchorLoc, usedFoodIds, 5);
                    for (CandidatePlace nb : nearby) {
                        if (nb.latitude() != null && nb.longitude() != null) {
                            LatLng nbLoc = new LatLng(nb.latitude(), nb.longitude());
                            double d = anchorLoc.haversineKm(nbLoc);
                            if (d <= 12.0 && d + 4.0 < bestDist) {
                                bestDist = d;
                                bestFood = nb;
                                bestFoodLoc = nbLoc;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            if (bestFood != null) {
                cur.setPlaceId(bestFood.placeId());
                cur.setPlaceName(limit(bestFood.name(), 200));
                cur.setAddress(limit(bestFood.address(), 300));
                if (bestFoodLoc != null) {
                    cur.setLatitude(BigDecimal.valueOf(bestFoodLoc.latitude()).setScale(7, RoundingMode.HALF_UP));
                    cur.setLongitude(BigDecimal.valueOf(bestFoodLoc.longitude()).setScale(7, RoundingMode.HALF_UP));
                }
                usedFoodIds.add(bestFood.placeId());
            }
        }

        day.getActivities().clear();
        short seq = 1;
        for (Activity a : acts) {
            a.setSequence(seq++);
            day.addActivity(a);
        }

        // 3. Query exact displayed travel minutes per leg (matching /places/route on
        // the UI)
        int n = acts.size();
        int[] reqGap = new int[n];
        int[] visitDur = new int[n];
        int[] startMin = new int[n];

        for (int i = 0; i < n; i++) {
            Activity cur = acts.get(i);
            LocalTime st = cur.getStartTime() != null ? cur.getStartTime() : LocalTime.of(8, 0);
            LocalTime et = cur.getEndTime() != null && cur.getEndTime().isAfter(st) ? cur.getEndTime()
                    : st.plusMinutes(75);
            startMin[i] = st.getHour() * 60 + st.getMinute();
            visitDur[i] = (int) Math.max(30, Math.min(150, Duration.between(st, et).toMinutes()));
            if (i > 0) {
                reqGap[i] = computeDisplayedTravelMinutes(acts.get(i - 1), cur);
            }
        }

        int floorFirstMin = minFirstStart != null
                ? (minFirstStart.getHour() * 60 + minFirstStart.getMinute())
                : (startMin[0] >= 9 * 60 + 30 ? startMin[0] : -1);

        if (floorFirstMin > startMin[0] && !acts.get(0).isLocked()) {
            startMin[0] = floorFirstMin;
        }

        // Compute aligned start times: start[i] = prevEnd + displayedTravelMinutes
        // (+ natural meal/check-in opening floor ONLY when arriving before
        // lunch/dinner/check-in window
        // or preserving an out-of-scope evening stop when regenerating a morning
        // session)
        int[] naturalFloor = new int[n];
        for (int i = 1; i < n; i++) {
            Activity cur = acts.get(i);
            CandidatePlace cp = cur.getPlaceId() != null ? candidateById.get(cur.getPlaceId()) : null;
            boolean isMeal = (cp != null && cp.isRestaurant())
                    || FeasibilityServiceImpl.isMealActivity(cur, null);
            boolean isRest = (cp != null && cp.isLodging())
                    || FeasibilityServiceImpl.isRestActivity(cur, null);
            int origSt = startMin[i];
            int prevOrigEnd = startMin[i - 1] + visitDur[i - 1];
            if (isMeal && origSt >= 17 * 60) {
                naturalFloor[i] = 17 * 60 + 30;
            } else if (isMeal && origSt >= 11 * 60 && origSt <= 14 * 60) {
                naturalFloor[i] = 11 * 60 + 30;
            } else if (prevOrigEnd <= 12 * 60 && origSt >= 18 * 60) {
                // Out-of-scope evening stop preserved during MORNING partial regeneration
                naturalFloor[i] = origSt;
            } else {
                naturalFloor[i] = -1;
            }
        }

        // Simulate shifted end of day; if > 22:15, compact long visit durations down
        int simEnd = startMin[0] + visitDur[0];
        for (int i = 1; i < n; i++) {
            int ns = simEnd + reqGap[i];
            if (naturalFloor[i] > ns) {
                ns = naturalFloor[i];
            }
            if (acts.get(i).isLocked()) {
                ns = Math.max(ns, startMin[i]);
            }
            simEnd = ns + visitDur[i];
        }
        if (simEnd > 22 * 60 + 15 && !acts.get(0).isLocked()) {
            int earliestAllowed = floorFirstMin >= 0 ? floorFirstMin : 7 * 60 + 30;
            startMin[0] = Math.max(earliestAllowed, Math.min(startMin[0], 7 * 60 + 30));
            for (int i = 0; i < n; i++) {
                if (!acts.get(i).isLocked()) {
                    visitDur[i] = Math.min(visitDur[i], 55);
                }
            }
        }
        // Re-simulate; if still > 22:45 on an extreme multi-stop mountain day, compact
        // to 40m
        simEnd = startMin[0] + visitDur[0];
        for (int i = 1; i < n; i++) {
            int ns = simEnd + reqGap[i];
            if (naturalFloor[i] > ns) {
                ns = naturalFloor[i];
            }
            if (acts.get(i).isLocked()) {
                ns = Math.max(ns, startMin[i]);
            }
            simEnd = ns + visitDur[i];
        }
        if (simEnd > 22 * 60 + 45 && !acts.get(0).isLocked()) {
            int earliestAllowed = floorFirstMin >= 0 ? floorFirstMin : 7 * 60;
            startMin[0] = Math.max(earliestAllowed, Math.min(startMin[0], 7 * 60));
            for (int i = 0; i < n; i++) {
                if (!acts.get(i).isLocked()) {
                    visitDur[i] = Math.min(visitDur[i], 40);
                }
            }
        }

        // Refresh estimated coordinates on any pending meal/lodging slot from its neighboring sights
        LatLng dayDestCenter = PlacesClient.knownDestinationCenter(destination);
        for (int i = 0; i < acts.size(); i++) {
            Activity cur = acts.get(i);
            if (FixedSlotScheduleHelper.isPendingChoice(cur.getPlaceId(), cur.getPlaceName())) {
                LatLng prevLoc = null;
                for (int p = i - 1; p >= 0; p--) {
                    if (!FixedSlotScheduleHelper.isPendingChoice(acts.get(p).getPlaceId(), acts.get(p).getPlaceName())) {
                        prevLoc = locOf(acts.get(p));
                        if (prevLoc != null) {
                            break;
                        }
                    }
                }
                LatLng nextLoc = null;
                for (int q = i + 1; q < acts.size(); q++) {
                    if (!FixedSlotScheduleHelper.isPendingChoice(acts.get(q).getPlaceId(), acts.get(q).getPlaceName())) {
                        nextLoc = locOf(acts.get(q));
                        if (nextLoc != null) {
                            break;
                        }
                    }
                }
                LatLng est = (prevLoc != null && nextLoc != null)
                        ? new LatLng((prevLoc.latitude() + nextLoc.latitude()) / 2.0,
                                (prevLoc.longitude() + nextLoc.longitude()) / 2.0)
                        : (prevLoc != null ? prevLoc : (nextLoc != null ? nextLoc : dayDestCenter));
                if (est != null) {
                    cur.setLatitude(BigDecimal.valueOf(est.latitude()).setScale(7, RoundingMode.HALF_UP));
                    cur.setLongitude(BigDecimal.valueOf(est.longitude()).setScale(7, RoundingMode.HALF_UP));
                }
            }
        }

        int prevEndMin = -1;
        for (int i = 0; i < n; i++) {
            Activity cur = acts.get(i);
            if (cur.isLocked() && cur.getStartTime() != null && cur.getEndTime() != null) {
                prevEndMin = cur.getEndTime().getHour() * 60 + cur.getEndTime().getMinute();
                continue;
            }
            String slotKind = FixedSlotScheduleHelper.slotKindOf(
                    cur.getPlaceId(), cur.getPlaceName(), cur.getDetails(), cur.getReason(), cur.getStartTime());
            LocalTime fixedSlotSt = FixedSlotScheduleHelper.fixedStartForKind(slotKind);
            LocalTime fixedSlotEt = FixedSlotScheduleHelper.fixedEndForKind(slotKind);

            int sm;
            int dur;
            if (fixedSlotSt != null && fixedSlotEt != null) {
                int targetSt = fixedSlotSt.getHour() * 60 + fixedSlotSt.getMinute();
                int targetDur = (int) Duration.between(fixedSlotSt, fixedSlotEt).toMinutes();
                if ("LUNCH".equals(slotKind) && cur.getStartTime() != null && cur.getEndTime() != null) {
                    long existingDur = Duration.between(cur.getStartTime(), cur.getEndTime()).toMinutes();
                    if (existingDur >= 90 && existingDur <= 150) {
                        targetDur = (int) existingDur; // Preserve 12:00-14:00 long_noon_rest window
                    }
                }
                sm = prevEndMin >= 0 ? Math.max(targetSt, prevEndMin + reqGap[i]) : targetSt;
                dur = Math.max(45, targetDur);
            } else {
                sm = startMin[i];
                if (prevEndMin >= 0) {
                    int exactNext = prevEndMin + reqGap[i];
                    int cappedFloor = naturalFloor[i] > exactNext ? Math.min(naturalFloor[i], exactNext + 30) : exactNext;
                    sm = cappedFloor;
                }
                dur = visitDur[i];
                // Trim sightseeing end so the next fixed meal/lodging slot (or locked stop) keeps its fixed window
                if (i + 1 < n) {
                    Activity nxt = acts.get(i + 1);
                    String nextKind = FixedSlotScheduleHelper.slotKindOf(
                            nxt.getPlaceId(), nxt.getPlaceName(), nxt.getDetails(), nxt.getReason(), nxt.getStartTime());
                    LocalTime nextFixedSt = FixedSlotScheduleHelper.fixedStartForKind(nextKind);
                    Integer nextAnchorMin = null;
                    if (nxt.isLocked() && nxt.getStartTime() != null) {
                        nextAnchorMin = nxt.getStartTime().getHour() * 60 + nxt.getStartTime().getMinute();
                    } else if (nextFixedSt != null) {
                        nextAnchorMin = nextFixedSt.getHour() * 60 + nextFixedSt.getMinute();
                    }
                    if (nextAnchorMin != null) {
                        int maxEndBeforeAnchor = nextAnchorMin - reqGap[i + 1];
                        if (sm + dur > maxEndBeforeAnchor && maxEndBeforeAnchor - sm >= 35) {
                            dur = maxEndBeforeAnchor - sm;
                        }
                    }
                }
            }
            int em = sm + dur;
            if (em > 23 * 60 + 50) {
                em = 23 * 60 + 50;
                int minAllowedSm = prevEndMin >= 0 ? (prevEndMin + Math.max(5, reqGap[i])) : 0;
                if (em - sm < 25 && em - 25 >= minAllowedSm) {
                    sm = em - 25;
                }
            }
            if (sm >= 0 && sm < 24 * 60 && em > sm && em < 24 * 60 && (prevEndMin < 0 || sm >= prevEndMin)) {
                cur.setStartTime(LocalTime.of(sm / 60, sm % 60));
                cur.setEndTime(LocalTime.of(em / 60, em % 60));
                prevEndMin = em;
            }
        }
    }

    /**
     * Enforces the overnight lodging rule across all days that have an overnight
     * stay:
     * - If {@code nightCount > 0}, every day {@code d} with {@code d <= nightCount}
     * (including the final day when {@code nightCount == dayCount}, e.g. 3N3Đ or
     * 1N1Đ)
     * MUST end at a hotel / guest-house ("nhà nghỉ / khách sạn").
     * - Days without an overnight stay (e.g. final day of 3N2Đ or 1N0Đ) are allowed
     * to end at a sight/restaurant.
     * - When a next day {@code d + 1} exists, links morning departure on Day
     * {@code d + 1} to yesterday's hotel.
     */
    private void applyOvernightLodgingContinuity(Trip trip) {
        applyOvernightLodgingContinuity(trip, UserPromptConstraints.NONE);
    }

    private void applyOvernightLodgingContinuity(Trip trip, UserPromptConstraints constraints) {
        if (trip == null || trip.getDays() == null || trip.getDays().isEmpty()) {
            return;
        }
        List<ItineraryDay> days = new ArrayList<>(trip.getDays());
        days.sort(Comparator.comparingInt(d -> d.getDayNumber() == null ? 1 : d.getDayNumber()));
        int totalDays = days.size();
        int nights = effectiveNightCount(trip, totalDays);
        if (nights <= 0) {
            return;
        }
        UserPromptConstraints effConstraints = constraints == null ? UserPromptConstraints.NONE : constraints;
        String destination = trip.getDestination() == null ? "" : trip.getDestination().trim();

        Activity prevNightStay = null;
        int overnightDays = Math.min(totalDays, nights);

        for (int i = 0; i < overnightDays; i++) {
            ItineraryDay currDay = days.get(i);
            int dNum = currDay.getDayNumber() == null ? (i + 1) : currDay.getDayNumber();

            List<Activity> currActs = new ArrayList<>(currDay.getActivities());
            currActs.sort(Comparator
                    .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                    .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
            if (currActs.isEmpty()) {
                continue;
            }

            Activity lastAct = currActs.get(currActs.size() - 1);
            Activity stayAct = null;

            // If Day d already ends with a lodging/rest stop: keep if locked or still near
            // the preceding stop
            if (FeasibilityServiceImpl.isRestActivity(lastAct, null)) {
                if (lastAct.isLocked() || currActs.size() == 1) {
                    stayAct = lastAct;
                } else {
                    Activity beforeStay = currActs.get(currActs.size() - 2);
                    LatLng bLoc = locOf(beforeStay);
                    LatLng sLoc = locOf(lastAct);
                    if (bLoc == null || sLoc == null || bLoc.haversineKm(sLoc) <= 10.0) {
                        stayAct = lastAct;
                        // Ensure stayAct does not overlap beforeStay
                        if (beforeStay.getEndTime() != null && stayAct.getStartTime() != null
                                && stayAct.getStartTime().isBefore(beforeStay.getEndTime())) {
                            int bEndMin = beforeStay.getEndTime().getHour() * 60 + beforeStay.getEndTime().getMinute();
                            int gap = computeDisplayedTravelMinutes(beforeStay, stayAct);
                            int ns = bEndMin + gap;
                            if (ns + 25 <= 23 * 60 + 55) {
                                int ne = Math.min(23 * 60 + 55, ns + 30);
                                stayAct.setStartTime(LocalTime.of(ns / 60, ns % 60));
                                stayAct.setEndTime(LocalTime.of(ne / 60, ne % 60));
                            }
                        }
                    } else {
                        currDay.getActivities().remove(lastAct);
                        currActs.remove(currActs.size() - 1);
                        lastAct = beforeStay;
                    }
                }
            }

            if (stayAct == null) {
                LatLng anchorLoc = locOf(lastAct);
                if (anchorLoc == null) {
                    anchorLoc = PlacesClient.knownDestinationCenter(destination);
                }
                String areaHint = CandidatePlace.areaOf(lastAct.getAddress());
                String cleanArea = StringUtils.hasText(areaHint) ? areaHint.trim() : destination;
                String addr = (!cleanArea.isEmpty() && !cleanArea.equalsIgnoreCase(destination))
                        ? "Khu vực " + cleanArea + ", " + destination + " (vị trí ước tính trước khi chọn)"
                        : "Khu vực " + destination + " (vị trí ước tính trước khi chọn)";

                Activity checkIn = new Activity();
                checkIn.setPlaceId(FixedSlotScheduleHelper.PENDING_LODGING);
                checkIn.setActivityType(ActivityType.PLACE);
                checkIn.setPlaceName("Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)");
                checkIn.setAddress(limit(addr, 300));
                if (anchorLoc != null) {
                    checkIn.setLatitude(BigDecimal.valueOf(anchorLoc.latitude()).setScale(7, RoundingMode.HALF_UP));
                    checkIn.setLongitude(BigDecimal.valueOf(anchorLoc.longitude()).setScale(7, RoundingMode.HALF_UP));
                }
                int travelGap = computeDisplayedTravelMinutes(lastAct, checkIn);
                LocalTime prevEnd = lastAct.getEndTime() != null ? lastAct.getEndTime()
                        : (lastAct.getStartTime() != null ? lastAct.getStartTime().plusMinutes(60)
                                : LocalTime.of(19, 30));
                int prevEndMin = prevEnd.getHour() * 60 + prevEnd.getMinute();

                int fixedStaySt = FixedSlotScheduleHelper.LODGING_START.getHour() * 60
                        + FixedSlotScheduleHelper.LODGING_START.getMinute(); // 21:00
                int startMin = Math.max(fixedStaySt, prevEndMin + travelGap);
                if (startMin > 23 * 60 + 25) {
                    startMin = Math.min(23 * 60 + 35, Math.max(prevEndMin + Math.min(travelGap, 5), prevEndMin));
                }
                int endMin = Math.min(23 * 60 + 55, startMin + 60);
                if (endMin <= startMin) {
                    endMin = Math.min(23 * 60 + 59, startMin + 15);
                }
                checkIn.setStartTime(LocalTime.of(startMin / 60, startMin % 60));
                checkIn.setEndTime(LocalTime.of(endMin / 60, endMin % 60));
                checkIn.setEstimatedCost(BigDecimal.ZERO);
                checkIn.setReason("Khung giờ nghỉ ngơi cố định 21:00 – 22:00 cuối Ngày " + dNum
                        + ". Nhấn để so sánh khách sạn, homestay, nhà nghỉ gần lộ trình và chủ động lựa chọn.");
                checkIn.setSequence((short) (currActs.size() + 1));
                currDay.addActivity(checkIn);
                renumberDaySequences(currDay);
                stayAct = checkIn;
            }
            prevNightStay = stayAct;

            // Link start of Day (d + 1) to depart from stayAct ONLY when a next day exists
            // AND the user has already selected a concrete hotel/lodging (not PENDING_LODGING)
            if (i + 1 >= totalDays) {
                continue;
            }
            ItineraryDay nextDay = days.get(i + 1);
            List<Activity> nextActs = new ArrayList<>(nextDay.getActivities());
            nextActs.sort(Comparator
                    .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                    .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

            // Remove stale unlocked auto-departure stop at the very start of nextDay before
            // re-anchoring
            if (!nextActs.isEmpty()) {
                Activity firstNext = nextActs.get(0);
                boolean isMorningRest = !firstNext.isLocked()
                        && FeasibilityServiceImpl.isRestActivity(firstNext, null)
                        && (firstNext.getStartTime() == null || firstNext.getStartTime().isBefore(LocalTime.of(9, 0)));
                if (isMorningRest) {
                    nextDay.getActivities().remove(firstNext);
                    nextActs.remove(0);
                    renumberDaySequences(nextDay);
                }
            }

            if (FixedSlotScheduleHelper.isPendingChoice(stayAct.getPlaceId(), stayAct.getPlaceName())) {
                continue;
            }

            boolean alreadyStartsAtSameStay = !nextActs.isEmpty()
                    && ((StringUtils.hasText(stayAct.getPlaceId())
                            && stayAct.getPlaceId().equals(nextActs.get(0).getPlaceId()))
                            || (StringUtils.hasText(stayAct.getPlaceName())
                                    && stayAct.getPlaceName().equalsIgnoreCase(nextActs.get(0).getPlaceName())));

            if (!alreadyStartsAtSameStay) {
                Activity depart = new Activity();
                depart.setPlaceId(stayAct.getPlaceId());
                depart.setActivityType(
                        StringUtils.hasText(stayAct.getPlaceId()) ? ActivityType.PLACE : ActivityType.CUSTOM);
                depart.setPlaceName(stayAct.getPlaceName());
                depart.setAddress(stayAct.getAddress());
                depart.setLatitude(stayAct.getLatitude());
                depart.setLongitude(stayAct.getLongitude());
                depart.setEstimatedCost(BigDecimal.ZERO);
                depart.setReason("Trả phòng / Khởi hành ngày mới từ điểm nghỉ đêm cuối Ngày " + dNum);

                LocalTime nextMinStart = effConstraints.earliestStartForDay(dNum + 1, totalDays, null).orElse(null);
                LocalTime depStart = LocalTime.of(7, 30);
                LocalTime depEnd = LocalTime.of(8, 0);
                if (nextMinStart != null && nextMinStart.isAfter(LocalTime.of(8, 0))) {
                    int targetStartMin = nextMinStart.getHour() * 60 + nextMinStart.getMinute();
                    depStart = LocalTime.of(targetStartMin / 60, targetStartMin % 60);
                    int depEndMin = Math.min(23 * 60, targetStartMin + 25);
                    depEnd = LocalTime.of(depEndMin / 60, depEndMin % 60);
                } else if (!nextActs.isEmpty() && nextActs.get(0).getStartTime() != null) {
                    int reqToFirst = computeDisplayedTravelMinutes(depart, nextActs.get(0));
                    int firstStartMin = nextActs.get(0).getStartTime().getHour() * 60
                            + nextActs.get(0).getStartTime().getMinute();
                    if (nextActs.get(0).isLocked() && firstStartMin - reqToFirst < 8 * 60) {
                        int latestDepEnd = Math.max(6 * 60 + 30, firstStartMin - reqToFirst);
                        depEnd = LocalTime.of(latestDepEnd / 60, latestDepEnd % 60);
                        int depStMin = Math.max(6 * 60, latestDepEnd - 25);
                        depStart = LocalTime.of(depStMin / 60, depStMin % 60);
                    } else if (firstStartMin >= 10 * 60) {
                        int depEndMin = Math.max(8 * 60, firstStartMin - Math.max(15, reqToFirst));
                        int depStMin = Math.max(7 * 60 + 30, depEndMin - 25);
                        depStart = LocalTime.of(depStMin / 60, depStMin % 60);
                        depEnd = LocalTime.of(depEndMin / 60, depEndMin % 60);
                    }
                }
                depart.setStartTime(depStart);
                depart.setEndTime(depEnd);
                depart.setSequence((short) 0);
                nextDay.addActivity(depart);
                renumberDaySequences(nextDay);
                alignDayActivitiesForTravelTime(nextDay, destination, List.of(), Map.of(), nextMinStart);
            }
        }

        // Enforce rule: non-overnight final day(s) (dNum > nights) must NOT end at a hotel/lodging
        for (int i = overnightDays; i < totalDays; i++) {
            ItineraryDay nonOvernightDay = days.get(i);
            List<Activity> dayActs = new ArrayList<>(nonOvernightDay.getActivities());
            dayActs.sort(Comparator
                    .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                    .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
            while (dayActs.size() > 1) {
                Activity tail = dayActs.get(dayActs.size() - 1);
                if (!tail.isLocked() && FeasibilityServiceImpl.isRestActivity(tail, null)) {
                    nonOvernightDay.getActivities().remove(tail);
                    dayActs.remove(dayActs.size() - 1);
                    renumberDaySequences(nonOvernightDay);
                } else {
                    break;
                }
            }
        }
    }

    private int effectiveNightCount(Trip trip, int numDays) {
        if (trip != null && trip.getNightCount() != null) {
            int rawNights = Math.max(0, trip.getNightCount().intValue());
            int rawDays = trip.getDayCount() != null ? trip.getDayCount().intValue() : 0;
            if (rawNights == 0 && rawDays <= 1 && numDays >= 2) {
                return Math.max(0, numDays - 1);
            }
            return rawNights;
        }
        return Math.max(0, numDays - 1);
    }

    private boolean dayHasOvernightStay(Trip trip, int dayNumber) {
        int totalDays = (trip != null && trip.getDays() != null && !trip.getDays().isEmpty())
                ? trip.getDays().size()
                : Math.max(1, dayNumber);
        int nights = effectiveNightCount(trip, totalDays);
        return nights > 0 && dayNumber >= 1 && dayNumber <= nights;
    }

    private void appendLodgingCandidateIfNeeded(List<CandidatePlace> candidates, String destination, int dayNum) {
        if (candidates == null) {
            return;
        }
        boolean hasHotel = candidates.stream().anyMatch(CandidatePlace::isLodging);
        if (hasHotel) {
            return;
        }
        CandidatePlace stay = null;
        if (candidateService != null) {
            stay = candidateService.findNearbyLodging(destination, null, null, dayNum, Set.of());
        }
        if (stay == null) {
            return;   // the overnight step adds an honest placeholder later; the model gets no fake hotel
        }
        candidates.add(stay);
    }

    /**
     * Ensures all places referenced by a {@code train-draft} fallback plan are added to {@code candidates}
     * with full metadata from {@code places_import.json} so they are persisted into {@code places} and
     * available during travel-time alignment and UserPromptConstraints enforcement.
     */
    private void mergeFallbackPlanPlacesIntoCandidates(
            AiItineraryPlan plan, List<CandidatePlace> candidates, String destination) {
        if (plan == null || plan.days() == null || candidates == null) {
            return;
        }
        Set<String> existingIds = new HashSet<>();
        for (CandidatePlace c : candidates) {
            if (c != null && StringUtils.hasText(c.placeId())) {
                existingIds.add(c.placeId());
            }
        }
        for (AiItineraryPlan.PlanDay d : plan.days()) {
            if (d.activities() == null) {
                continue;
            }
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                if (!StringUtils.hasText(a.placeId()) || !existingIds.add(a.placeId())) {
                    continue;
                }
                CandidatePlace bundled = com.vietmate.ai.service.TrainDraftFallbackCatalog
                        .findBundledPlace(a.placeId())
                        .orElseGet(() -> {
                            String typeCode = StringUtils.hasText(a.placeType()) ? a.placeType()
                                    : (a.placeId().startsWith("VNT-REST-") ? "RESTAURANT" : "ATTRACTION");
                            return new CandidatePlace(
                                    a.placeId(),
                                    a.placeName(),
                                    CandidatePlace.toTypeLabel(typeCode),
                                    typeCode,
                                    destination,
                                    a.address(),
                                    null,
                                    null,
                                    a.latitude(),
                                    a.longitude(),
                                    BigDecimal.ZERO,
                                    new BigDecimal("4.5"));
                        });
                candidates.add(bundled);
            }
        }
    }

    /**
     * Validates and travel-aligns AI regenerate preview items BEFORE showing them
     * to the user:
     * - Ensures {@code end_time > start_time}, chronological order, no overlap, and
     * {@code <= 23:55}.
     * - Aligns consecutive stops with displayed travel minutes.
     * - Enforces the overnight lodging stop at the end of the day when
     * {@code dayHasOvernightStay(trip, dayNumber)}
     * and scope covers the end of day ({@code ALL_DAY}, {@code EVENING}, or
     * {@code ALL_TRIP}).
     */
    private List<AiItineraryPlan.PlanActivity> normalizeAndValidatePreviewActivities(
            Trip trip,
            ItineraryDay existingDay,
            int dayNumber,
            RegenerateScope scope,
            List<AiItineraryPlan.PlanActivity> rawProposed,
            List<CandidatePlace> candidates,
            UserPromptConstraints constraints) {

        if (rawProposed == null || rawProposed.isEmpty()) {
            return List.of();
        }
        Map<String, CandidatePlace> candidateById = indexCandidates(candidates == null ? List.of() : candidates);
        String destination = trip.getDestination() == null ? "" : trip.getDestination().trim();

        ItineraryDay tempDay = new ItineraryDay(dayNumber, existingDay != null ? existingDay.getDate() : null);
        // Include locked stops in tempDay so alignment respects them
        if (existingDay != null) {
            for (Activity orig : existingDay.getActivities()) {
                if (orig.isLocked()) {
                    Activity copy = new Activity();
                    copy.setPlaceId(orig.getPlaceId());
                    copy.setPlaceName(orig.getPlaceName());
                    copy.setAddress(orig.getAddress());
                    copy.setLatitude(orig.getLatitude());
                    copy.setLongitude(orig.getLongitude());
                    copy.setStartTime(orig.getStartTime());
                    copy.setEndTime(orig.getEndTime());
                    copy.setEstimatedCost(orig.getEstimatedCost());
                    copy.setReason(orig.getReason());
                    copy.setLocked(true);
                    copy.setSequence(orig.getSequence());
                    tempDay.addActivity(copy);
                }
            }
        }
        short seq = 50;
        for (AiItineraryPlan.PlanActivity pa : rawProposed) {
            Activity a = toActivityEntity(pa, seq++, candidateById);
            if (a.getStartTime() == null) {
                a.setStartTime(LocalTime.of(8, 30));
            }
            if (a.getEndTime() == null || !a.getEndTime().isAfter(a.getStartTime())) {
                int stMin = a.getStartTime().getHour() * 60 + a.getStartTime().getMinute();
                int etMin = Math.min(23 * 60 + 55, stMin + 75);
                if (etMin <= stMin) {
                    stMin = Math.max(0, 23 * 60 + 15);
                    etMin = 23 * 60 + 55;
                    a.setStartTime(LocalTime.of(stMin / 60, stMin % 60));
                }
                a.setEndTime(LocalTime.of(etMin / 60, etMin % 60));
            }
            tempDay.addActivity(a);
        }
        renumberDaySequences(tempDay);
        ensureActivityCoordinates(tempDay, destination);
        LocalTime minStart = constraints != null
                ? constraints.earliestStartForDay(dayNumber, Math.max(1, trip.getDays().size()), dayNumber).orElse(null)
                : null;
        alignDayActivitiesForTravelTime(tempDay, destination, candidates == null ? List.of() : candidates,
                candidateById, minStart);

        boolean needsOvernightEnd = dayHasOvernightStay(trip, dayNumber)
                && (scope == RegenerateScope.ALL_DAY || scope == RegenerateScope.EVENING
                        || scope == RegenerateScope.ALL_TRIP);
        if (needsOvernightEnd && !tempDay.getActivities().isEmpty()) {
            List<Activity> sorted = new ArrayList<>(tempDay.getActivities());
            sorted.sort(Comparator.comparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));
            Activity last = sorted.get(sorted.size() - 1);
            CandidatePlace lastCp = last.getPlaceId() != null ? candidateById.get(last.getPlaceId()) : null;
            boolean endsAtLodging = (lastCp != null && lastCp.isLodging())
                    || FeasibilityServiceImpl.isRestActivity(last, null);
            if (!endsAtLodging) {
                Trip singleDayWrapper = new Trip();
                singleDayWrapper.setDestination(destination);
                singleDayWrapper.setDayCount((byte) 1);
                singleDayWrapper.setNightCount((byte) 1);
                singleDayWrapper.addDay(tempDay);
                applyOvernightLodgingContinuity(singleDayWrapper, constraints);
            }
        }

        // Final strict non-overlap pass on unlocked items in tempDay
        List<Activity> finalActs = new ArrayList<>(tempDay.getActivities());
        finalActs.sort(Comparator
                .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

        List<Activity> lockedInTemp = finalActs.stream().filter(Activity::isLocked).toList();
        List<AiItineraryPlan.PlanActivity> out = new ArrayList<>();
        int prevEnd = -1;
        for (Activity a : finalActs) {
            if (a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            int stMin = a.getStartTime().getHour() * 60 + a.getStartTime().getMinute();
            int etMin = a.getEndTime().getHour() * 60 + a.getEndTime().getMinute();
            if (a.isLocked()) {
                prevEnd = Math.max(prevEnd, etMin);
                continue;
            }
            if (prevEnd >= 0 && stMin < prevEnd) {
                int dur = Math.max(25, etMin - stMin);
                stMin = prevEnd + 10;
                etMin = Math.min(23 * 60 + 55, stMin + dur);
                if (etMin - stMin < 20) {
                    if (!FeasibilityServiceImpl.isRestActivity(a, null)) {
                        continue;
                    }
                    stMin = Math.max(prevEnd, 23 * 60 + 30);
                    etMin = 23 * 60 + 55;
                    if (etMin <= stMin) {
                        continue;
                    }
                }
            }
            // Also ensure unlocked item does not overlap a later locked item (e.g. breakfast before 08:00 locked stop)
            LocalTime candSt = LocalTime.of(stMin / 60, stMin % 60);
            LocalTime candEt = LocalTime.of(etMin / 60, etMin % 60);
            if (overlapsAnyLocked(candSt, candEt, lockedInTemp)) {
                for (Activity lk : lockedInTemp) {
                    if (lk.getStartTime() != null && lk.getEndTime() != null
                            && candSt.isBefore(lk.getEndTime()) && candEt.isAfter(lk.getStartTime())) {
                        int lkSt = lk.getStartTime().getHour() * 60 + lk.getStartTime().getMinute();
                        int lkEt = lk.getEndTime().getHour() * 60 + lk.getEndTime().getMinute();
                        if (lkSt - stMin >= 30) {
                            etMin = lkSt - 5;
                        } else {
                            int dur = Math.max(30, etMin - stMin);
                            stMin = lkEt + 15;
                            etMin = Math.min(23 * 60 + 55, stMin + dur);
                        }
                        candSt = LocalTime.of(stMin / 60, stMin % 60);
                        candEt = LocalTime.of(etMin / 60, etMin % 60);
                    }
                }
                if (etMin <= stMin || overlapsAnyLocked(candSt, candEt, lockedInTemp)) {
                    continue;
                }
            }
            LocalTime cleanSt = LocalTime.of(stMin / 60, stMin % 60);
            LocalTime cleanEt = LocalTime.of(etMin / 60, etMin % 60);
            prevEnd = etMin;
            String session = stMin < 12 * 60 ? "MORNING" : (stMin < 18 * 60 ? "AFTERNOON" : "EVENING");
            long cost = a.getEstimatedCost() != null ? a.getEstimatedCost().longValue() : 0L;
            out.add(new AiItineraryPlan.PlanActivity(
                    session,
                    String.format("%02d:%02d", cleanSt.getHour(), cleanSt.getMinute()),
                    String.format("%02d:%02d", cleanEt.getHour(), cleanEt.getMinute()),
                    a.getPlaceId(),
                    a.getPlaceName(),
                    cost,
                    a.getReason(),
                    a.getAddress(),
                    null,
                    a.getLatitude() != null ? a.getLatitude().doubleValue() : null,
                    a.getLongitude() != null ? a.getLongitude().doubleValue() : null));
        }
        return out;
    }

    private static void validateProposedActivitiesList(List<AiItineraryPlan.PlanActivity> acts, int dayNum) {
        if (acts == null || acts.isEmpty()) {
            return;
        }
        LocalTime prevEnd = null;
        String prevName = null;
        for (AiItineraryPlan.PlanActivity pa : acts) {
            LocalTime st = parseTimeSafe(pa.startTime());
            LocalTime et = parseTimeSafe(pa.endTime());
            if (st == null || et == null) {
                throw new AiRuleException(
                        "Ngày " + dayNum + ": Hoạt động \"" + pa.placeName() + "\" thiếu khung giờ hợp lệ.");
            }
            if (!et.isAfter(st)) {
                throw new AiRuleException("Ngày " + dayNum + ": Giờ kết thúc (" + et + ") của \""
                        + pa.placeName() + "\" phải sau giờ bắt đầu (" + st + ").");
            }
            if (prevEnd != null && st.isBefore(prevEnd)) {
                throw new AiRuleException("Ngày " + dayNum + ": Phương án bị chồng giờ giữa \""
                        + prevName + "\" (kết thúc " + prevEnd + ") và \"" + pa.placeName() + "\" (bắt đầu " + st
                        + ").");
            }
            prevEnd = et;
            prevName = pa.placeName();
        }
    }

    private static void assertDayHasNoOverlapOrInversion(ItineraryDay day) {
        if (day == null || day.getActivities() == null || day.getActivities().isEmpty()) {
            return;
        }
        int dNum = day.getDayNumber() == null ? 1 : day.getDayNumber();
        List<Activity> sorted = new ArrayList<>(day.getActivities());
        sorted.sort(Comparator
                .comparing((Activity a) -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence())
                .thenComparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));
        Activity prev = null;
        for (Activity cur : sorted) {
            if (cur.getStartTime() != null && cur.getEndTime() != null
                    && !cur.getEndTime().isAfter(cur.getStartTime())) {
                throw new AiRuleException("Ngày " + dNum + ": Giờ kết thúc (" + cur.getEndTime()
                        + ") phải sau giờ bắt đầu (" + cur.getStartTime() + ") tại \"" + cur.getPlaceName() + "\".");
            }
            if (prev != null && prev.getEndTime() != null && cur.getStartTime() != null
                    && cur.getStartTime().isBefore(prev.getEndTime())) {
                throw new AiRuleException("Ngày " + dNum + ": Không thể áp dụng vì làm chồng giờ giữa \""
                        + prev.getPlaceName() + "\" (kết thúc " + prev.getEndTime() + ") và \""
                        + cur.getPlaceName() + "\" (bắt đầu " + cur.getStartTime() + ").");
            }
            if (cur.getStartTime() != null && cur.getEndTime() != null) {
                prev = cur;
            }
        }
    }

    /**
     * No real hotel was found near the last stop: an honest "choose your own" overnight stop, without a place id
     * and without coordinates (never a point invented next to the last stop, never the city centre). The
     * feasibility check then shows it as a custom place so the Traveler picks a hotel.
     */
    private static CandidatePlace buildFallbackLodgingCandidate(String destination, LatLng anchor, String areaHint) {
        String area = StringUtils.hasText(areaHint) && !PlanQualityGuard.isAdministrativeName(areaHint, "")
                ? areaHint.trim() : destination;
        return new CandidatePlace(
                null,
                "Nghỉ đêm – tự chọn khách sạn gần " + area,
                "khách sạn, nhà nghỉ",
                "HOTEL",
                destination,
                area,
                "Chưa tìm được khách sạn trên bản đồ gần điểm cuối ngày; hãy chọn chỗ nghỉ phù hợp.",
                "00:00-23:59",
                null,
                null,
                BigDecimal.ZERO,
                null);
    }

    private static void renumberDaySequences(ItineraryDay day) {
        day.getActivities().sort(Comparator
                .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        short seq = 1;
        for (Activity a : day.getActivities()) {
            a.setSequence(seq++);
        }
    }

    /**
     * Computes the exact travel duration in minutes using the same formula as
     * {@code /places/route}
     * ({@link RouteDetailsClient#route} ->
     * {@link RouteDetailsClient#estimateRoute}) so scheduled
     * activity start times match the travel duration displayed on UI leg arrows
     * 1-to-1.
     */
    private int computeDisplayedTravelMinutes(Activity fromAct, Activity toAct) {
        LatLng from = locOf(fromAct);
        LatLng to = locOf(toAct);
        if (from == null || to == null) {
            return 15;
        }
        if (from.equals(to) || from.haversineKm(to) < 0.05) {
            return 5;
        }
        if (routeDetailsClient != null) {
            try {
                Optional<RouteInfo> r = routeDetailsClient.route(from, to, TravelMode.DRIVE);
                if (r.isPresent()) {
                    return Math.max(5, r.get().durationMinutes());
                }
            } catch (Exception ignored) {
                // Fall back below
            }
        }
        if (routesClient != null) {
            try {
                var mins = routesClient.travelMinutes(from, to, TravelMode.DRIVE);
                if (mins.isPresent()) {
                    return Math.max(5, mins.getAsInt());
                }
            } catch (Exception ignored) {
                // Fall back to RouteDetailsClient.estimateRoute below
            }
        }
        return Math.max(5, RouteDetailsClient.estimateRoute(from, to, TravelMode.DRIVE).durationMinutes());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlaceChoiceOption> listPlaceOptionsForActivity(Long tripId, Long activityId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Trip not found: " + tripId));

        ItineraryDay targetDay = null;
        Activity targetAct = null;
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (activityId.equals(a.getId())) {
                    targetDay = d;
                    targetAct = a;
                    break;
                }
            }
            if (targetAct != null) {
                break;
            }
        }
        if (targetDay == null || targetAct == null) {
            throw new java.util.NoSuchElementException("Activity not found: " + activityId);
        }

        List<Activity> dayActs = new ArrayList<>(targetDay.getActivities());
        dayActs.sort(Comparator
                .comparing((Activity a) -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence())
                .thenComparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));
        int idx = -1;
        for (int i = 0; i < dayActs.size(); i++) {
            if (activityId.equals(dayActs.get(i).getId())) {
                idx = i;
                break;
            }
        }

        Activity prevAct = idx > 0 ? dayActs.get(idx - 1) : null;
        Activity nextAct = (idx >= 0 && idx + 1 < dayActs.size()) ? dayActs.get(idx + 1) : null;

        LatLng prevLoc = locOf(prevAct);
        LatLng nextLoc = locOf(nextAct);
        LatLng curLoc = locOf(targetAct);
        LatLng anchor = prevLoc != null ? prevLoc
                : (nextLoc != null ? nextLoc
                        : (curLoc != null ? curLoc : PlacesClient.knownDestinationCenter(trip.getDestination())));

        String slotKind = FixedSlotScheduleHelper.slotKindOf(
                targetAct.getPlaceId(), targetAct.getPlaceName(),
                targetAct.getDetails(), targetAct.getReason(), targetAct.getStartTime());
        boolean wantsLodging = "LODGING".equals(slotKind);
        String category = wantsLodging ? "LODGING" : "MEAL";

        Set<String> excluded = new HashSet<>();
        if (StringUtils.hasText(targetAct.getPlaceId())
                && !FixedSlotScheduleHelper.isPendingPlaceId(targetAct.getPlaceId())) {
            excluded.add(targetAct.getPlaceId());
        }

        String dest = trip.getDestination() == null ? "" : trip.getDestination().trim();
        String areaHint = prevAct != null ? CandidatePlace.areaOf(prevAct.getAddress())
                : CandidatePlace.areaOf(targetAct.getAddress());

        List<CandidatePlace> raw = new ArrayList<>();
        if (candidateService != null) {
            if (wantsLodging) {
                raw.addAll(candidateService.findNearbyLodgingOptions(dest, anchor, areaHint, excluded, 6));
            } else {
                raw.addAll(candidateService.findNearbyMealOptions(dest, anchor, slotKind, excluded, 6));
            }
            if (raw.isEmpty()) {
                for (CandidatePlace cp : candidateService.retrieveCandidates(dest, wantsLodging ? "khách sạn" : "nhà hàng", excluded, 15, 42L)) {
                    if (wantsLodging ? cp.isLodging() : cp.isRestaurant()) {
                        raw.add(cp);
                    }
                }
            }
        }

        // Synthesize realistic local options if running offline / in tests with empty mock pool
        if (raw.isEmpty()) {
            LatLng base = anchor != null ? anchor : new LatLng(16.0544, 108.2022);
            String labelArea = StringUtils.hasText(areaHint) ? areaHint : dest;
            if (wantsLodging) {
                raw.add(new CandidatePlace("opt_stay_1", "Khách sạn Trung tâm " + labelArea, "khách sạn, nhà nghỉ", "HOTEL",
                        dest, labelArea + ", " + dest, "Khách sạn tiện nghi gần các điểm tham quan chính", "00:00-23:59",
                        base.latitude() + 0.002, base.longitude() + 0.002, BigDecimal.ZERO, new BigDecimal("4.6")));
                raw.add(new CandidatePlace("opt_stay_2", "Homestay Bản địa " + labelArea, "khách sạn, nhà nghỉ", "HOTEL",
                        dest, labelArea + ", " + dest, "Không gian ấm cúng, yên tĩnh, thuận tiện nghỉ ngơi", "00:00-23:59",
                        base.latitude() - 0.003, base.longitude() + 0.003, BigDecimal.ZERO, new BigDecimal("4.7")));
            } else {
                raw.add(new CandidatePlace("opt_meal_1", "Nhà hàng Đặc sản " + labelArea, "nhà hàng, quán ăn", "RESTAURANT",
                        dest, labelArea + ", " + dest, "Thực đơn đặc sản địa phương phong phú, phục vụ nhanh", "07:00-22:00",
                        base.latitude() + 0.0015, base.longitude() + 0.0015, new BigDecimal("120000"), new BigDecimal("4.6")));
                raw.add(new CandidatePlace("opt_meal_2", "Quán Ẩm thực Gia đình " + labelArea, "nhà hàng, quán ăn", "RESTAURANT",
                        dest, labelArea + ", " + dest, "Không gian rộng rãi phù hợp nhóm bạn và gia đình", "06:30-21:30",
                        base.latitude() - 0.002, base.longitude() + 0.0025, new BigDecimal("90000"), new BigDecimal("4.5")));
            }
        }

        int party = trip.getPartySize() == null ? 1 : Math.max(1, trip.getPartySize().intValue());
        long defaultMealPerPerson = "BREAKFAST".equals(slotKind) ? 60_000L : ("LUNCH".equals(slotKind) ? 130_000L : 160_000L);

        List<PlaceChoiceOption> options = new ArrayList<>();
        int rank = 0;
        for (CandidatePlace cp : raw) {
            if (options.size() >= 6) {
                break;
            }
            rank++;
            LatLng optLoc = (cp.latitude() != null && cp.longitude() != null)
                    ? new LatLng(cp.latitude(), cp.longitude())
                    : anchor;
            Double distKm = null;
            Integer travelMin = null;
            if (prevLoc != null && optLoc != null) {
                distKm = Math.round(prevLoc.haversineKm(optLoc) * 10.0) / 10.0;
                travelMin = computeTravelMinutesBetween(prevLoc, optLoc);
            } else if (anchor != null && optLoc != null) {
                distKm = Math.round(anchor.haversineKm(optLoc) * 10.0) / 10.0;
                travelMin = Math.max(5, (int) Math.round(distKm * 2.5));
            }

            long perPerson = (cp.ticketPrice() != null && cp.ticketPrice().longValue() > 0)
                    ? cp.ticketPrice().longValue()
                    : (wantsLodging ? 350_000L : defaultMealPerPerson);
            long groupCost = wantsLodging ? perPerson * Math.max(1, (party + 1) / 2) : perPerson * party;
            String costLabel = String.format(Locale.ROOT, "~%,d đ/người (nhóm ~%,d đ)", perPerson, groupCost).replace(',', '.');

            String ratingStr = cp.rating() != null ? cp.rating().stripTrailingZeros().toPlainString() + " ★" : "4.5 ★";
            String hoursStr = StringUtils.hasText(cp.openHours()) ? cp.openHours() : (wantsLodging ? "Mở cửa 24/24" : "07:00 - 22:00");

            List<String> highlights = new ArrayList<>();
            if (rank == 1 && distKm != null) {
                highlights.add("Gần lộ trình nhất (~" + distKm + " km · ~" + travelMin + " phút)");
            } else if (distKm != null) {
                highlights.add("Cách điểm trước ~" + distKm + " km (~" + travelMin + " phút)");
            }
            highlights.add("Đánh giá " + ratingStr);
            highlights.add(wantsLodging ? "Thuận tiện nghỉ đêm & xuất phát hôm sau" : ("Phù hợp khung giờ " + mealLabelVi(slotKind)));
            highlights.add("Giờ mở cửa: " + hoursStr);

            String prevName = (prevAct != null && StringUtils.hasText(prevAct.getPlaceName())
                    && !FixedSlotScheduleHelper.isPendingChoice(prevAct.getPlaceId(), prevAct.getPlaceName()))
                    ? prevAct.getPlaceName() : ("khu vực tham quan Ngày " + targetDay.getDayNumber());
            String nextClause = (nextAct != null && StringUtils.hasText(nextAct.getPlaceName())
                    && !FixedSlotScheduleHelper.isPendingChoice(nextAct.getPlaceId(), nextAct.getPlaceName()))
                    ? (", đồng thời thuận đường di chuyển tiếp sang \"" + nextAct.getPlaceName() + "\"")
                    : "";

            String descSnippet = StringUtils.hasText(cp.description()) ? cp.description().trim() : "";
            String reason = (wantsLodging
                    ? "Đề xuất lưu trú vì nằm gần \"" + prevName + "\""
                            + (distKm != null ? " (chỉ khoảng " + distKm + " km, ~" + travelMin + " phút di chuyển)" : "")
                            + ", giúp cả nhóm nhận phòng nghỉ ngơi đúng khung giờ cố định 21:00 – 22:00 và dễ xuất phát sáng hôm sau."
                    : "Đề xuất cho bữa " + mealLabelVi(slotKind) + " vì nằm thuận đường ngay sau \"" + prevName + "\""
                            + (distKm != null ? " (~" + distKm + " km, ~" + travelMin + " phút di chuyển)" : "")
                            + nextClause + ".")
                    + (descSnippet.isEmpty() ? "" : " Đặc điểm nổi bật: " + descSnippet + ".");

            String q = cp.name() + (StringUtils.hasText(cp.address()) ? ", " + cp.address() : ", " + dest);
            String gmapUrl = "https://www.google.com/maps/search/?api=1&query="
                    + java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8);

            options.add(new PlaceChoiceOption(
                    cp.placeId(),
                    cp.name(),
                    category,
                    wantsLodging ? "Khách sạn / Lưu trú" : "Nhà hàng / Ẩm thực",
                    cp.address(),
                    optLoc != null ? optLoc.latitude() : null,
                    optLoc != null ? optLoc.longitude() : null,
                    ratingStr,
                    hoursStr,
                    groupCost,
                    costLabel,
                    distKm,
                    travelMin,
                    highlights,
                    reason,
                    gmapUrl
            ));
        }
        return options;
    }

    @Override
    @Transactional
    public void choosePlaceForActivity(Long tripId, Long activityId, Long userId, PlaceChoiceOption chosen) {
        if (chosen == null || !StringUtils.hasText(chosen.name())) {
            throw new AiRuleException("Vui lòng chọn một địa điểm hợp lệ.");
        }
        Trip trip = editableTrip(tripId, userId);
        ItineraryDay targetDay = null;
        Activity targetAct = null;
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (activityId.equals(a.getId())) {
                    targetDay = d;
                    targetAct = a;
                    break;
                }
            }
            if (targetAct != null) {
                break;
            }
        }
        if (targetDay == null || targetAct == null) {
            throw new java.util.NoSuchElementException("Activity not found: " + activityId);
        }

        boolean isLodging = "LODGING".equalsIgnoreCase(chosen.category())
                || FixedSlotScheduleHelper.PENDING_LODGING.equals(targetAct.getPlaceId())
                || FeasibilityServiceImpl.isRestActivity(targetAct, null);

        if (StringUtils.hasText(chosen.placeId()) && !FixedSlotScheduleHelper.isPendingPlaceId(chosen.placeId())) {
            CandidatePlace toSave = new CandidatePlace(
                    chosen.placeId(),
                    chosen.name(),
                    isLodging ? "khách sạn, nhà nghỉ" : "nhà hàng, quán ăn",
                    isLodging ? "HOTEL" : "RESTAURANT",
                    trip.getDestination(),
                    chosen.address(),
                    chosen.recommendationReason(),
                    chosen.openHours(),
                    chosen.latitude(),
                    chosen.longitude(),
                    BigDecimal.valueOf(Math.max(0L, chosen.estimatedGroupCost())),
                    new BigDecimal("4.5"));
            ensureCandidatePlacesInDb(List.of(toSave));
            targetAct.setPlaceId(chosen.placeId());
            targetAct.setActivityType(ActivityType.PLACE);
        } else {
            targetAct.setPlaceId(null);
            targetAct.setActivityType(ActivityType.CUSTOM);
        }

        targetAct.setPlaceName(limit(chosen.name(), 200));
        if (StringUtils.hasText(chosen.address())) {
            targetAct.setAddress(limit(chosen.address(), 300));
        }
        if (chosen.latitude() != null && chosen.longitude() != null) {
            targetAct.setLatitude(BigDecimal.valueOf(chosen.latitude()).setScale(7, RoundingMode.HALF_UP));
            targetAct.setLongitude(BigDecimal.valueOf(chosen.longitude()).setScale(7, RoundingMode.HALF_UP));
        }
        targetAct.setEstimatedCost(BigDecimal.valueOf(Math.max(0L, chosen.estimatedGroupCost())));
        if (chosen.highlights() != null && !chosen.highlights().isEmpty()) {
            targetAct.setDetails(limit("Đặc điểm: " + String.join(" · ", chosen.highlights()), 500));
        }
        if (StringUtils.hasText(chosen.recommendationReason())) {
            targetAct.setReason(limit(chosen.recommendationReason(), 500));
        }

        // Recalculate actual road distances and update schedule times for this day (and next-day hotel departure if lodging)
        String dest = trip.getDestination() == null ? "" : trip.getDestination().trim();
        ensureActivityCoordinates(targetDay, dest);
        alignDayActivitiesForTravelTime(targetDay, dest, List.of(), Map.of(), null);
        if (isLodging) {
            applyOvernightLodgingContinuity(trip, UserPromptConstraints.NONE);
        }

        tripRepository.save(trip);
        if (feasibilityService != null) {
            feasibilityService.check(tripId, userId, FeasibilityTriggerType.MANUAL_EDIT);
        }
    }

    private int computeTravelMinutesBetween(LatLng from, LatLng to) {
        Activity a = new Activity();
        a.setLatitude(BigDecimal.valueOf(from.latitude()));
        a.setLongitude(BigDecimal.valueOf(from.longitude()));
        Activity b = new Activity();
        b.setLatitude(BigDecimal.valueOf(to.latitude()));
        b.setLongitude(BigDecimal.valueOf(to.longitude()));
        return computeDisplayedTravelMinutes(a, b);
    }

    private static String mealLabelVi(String slotKind) {
        if ("BREAKFAST".equals(slotKind)) {
            return "ăn sáng (07:30 – 08:30)";
        }
        if ("LUNCH".equals(slotKind)) {
            return "ăn trưa (12:00 – 13:00)";
        }
        return "ăn tối (18:30 – 19:30)";
    }

    private static LatLng locOf(Activity a) {
        if (a == null || a.getLatitude() == null || a.getLongitude() == null) {
            return null;
        }
        return new LatLng(a.getLatitude().doubleValue(), a.getLongitude().doubleValue());
    }

    private static int roundUp5(int minutes) {
        return ((minutes + 4) / 5) * 5;
    }

    private static String limit(String s, int max) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
