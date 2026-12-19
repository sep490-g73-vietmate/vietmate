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
import com.vietmate.ai.service.AiGenerationProgressListener;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.AiPlanCache;
import com.vietmate.ai.service.AiPromptBuilder;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.FeasibilityRules;
import com.vietmate.ai.service.FinalPlanValidator;
import com.vietmate.ai.service.FixedSlotScheduleHelper;
import com.vietmate.ai.service.SightTiming;
import com.vietmate.ai.service.PlanQualityGuard;
import com.vietmate.ai.service.PlaceCandidateService;
import com.vietmate.ai.service.AiInputSafetyGuard;
import com.vietmate.ai.service.SpecialRequestCatalog;
import com.vietmate.ai.service.TripLegs;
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
import java.util.HashMap;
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
    public static final String MSG78_REGENERATE_FAILED = "AI chưa thể tạo lại phần lịch trình này lúc này. Lịch trình cũ được giữ nguyên. Vui lòng thử lại sau.";
    public static final String MSG80_NO_ALTERNATIVES = "Không tìm được địa điểm thay thế phù hợp ở gần. Hãy thử tự tìm kiếm địa điểm.";
    public static final String MSG85_ALL_LOCKED = "Mọi hoạt động của phần đã chọn đều đã khóa, không có hoạt động nào để tạo lại.";
    public static final String MSG08_SERVICE_ERROR = "Không kết nối được dịch vụ AI hoặc bản đồ lúc này. Vui lòng thử lại sau.";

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
    /**
     * Splits the budget into estimated price ranges of the meal / overnight cards
     * (itinerary module).
     */
    private com.vietmate.itinerary.service.TripCostEstimator costEstimator = new com.vietmate.itinerary.service.TripCostEstimator();

    @Autowired(required = false)
    public void setCostEstimator(com.vietmate.itinerary.service.TripCostEstimator costEstimator) {
        this.costEstimator = costEstimator;
    }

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

    private AiPlanCache planCache;
    private java.util.concurrent.Executor aiTaskExecutor;

    @Autowired(required = false)
    public void setAiCoinService(AiCoinService aiCoinService) {
        this.aiCoinService = aiCoinService;
    }

    @Autowired(required = false)
    public void setPlanCache(AiPlanCache planCache) {
        this.planCache = planCache;
    }

    @Autowired(required = false)
    public void setAiTaskExecutor(
            @org.springframework.beans.factory.annotation.Qualifier("aiTaskExecutor") java.util.concurrent.Executor aiTaskExecutor) {
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @Override
    @Transactional
    public Long generateItinerary(Long userId, ItineraryForm form, String extraPrompt) {
        return generateItinerary(userId, form, extraPrompt, AiGenerationProgressListener.NOOP);
    }

    @Override
    @Transactional
    public Long generateItinerary(Long userId, ItineraryForm form, String extraPrompt,
            AiGenerationProgressListener progressListener) {
        AiGenerationProgressListener progress = progressListener != null
                ? progressListener
                : AiGenerationProgressListener.NOOP;
        AiInputSafetyGuard.validateItineraryInputs(form, extraPrompt);
        // DR-08 (Bắc 18/11): the number of days is required; travel dates are optional
        // and fixed when the trip is
        // published (UC046), so an AI draft without a start date keeps Ngày 1, Ngày 2…
        // without dates.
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
        if (candidateService != null) {
            candidateService.requireKnownDestination(destination);
            if (StringUtils.hasText(form.getSecondDestination())) {
                candidateService.requireKnownDestination(form.getSecondDestination().trim());
            }
        }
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
        // UC041: one leg per destination (a second destination, or the nearby last
        // day); one leg = as before
        List<TripLegs.Leg> legs = TripLegs.split(destination, form.getSecondDestination(), form.getSecondDays(),
                form.isNearbyDay(), dayCount, nightCount);
        boolean multiLeg = legs.size() > 1;
        String specialDirective = SpecialRequestCatalog.toPromptDirective(specialCodes);
        long budgetVnd = (form.getBudget() != null && form.getBudget().signum() > 0)
                ? form.getBudget().longValue()
                : dayCount * 1_500_000L * Math.max(1, form.getPartySize() == null ? 1 : form.getPartySize());
        String pace = AiModelClient.normalizePace(
                form.getTravelStyle() != null ? form.getTravelStyle().name() : null);

        List<CandidatePlace> candidates = new ArrayList<>();
        List<AiItineraryPlan.PlanDay> mergedDays = new ArrayList<>();
        Map<Integer, Transfer> transfers = new HashMap<>();
        String planTitle = null;
        String planSummary = null;
        boolean usedRealAi = true;
        boolean allowPlanCache = planCache != null
                && !StringUtils.hasText(extraPrompt)
                && !StringUtils.hasText(form.getDescription());
        progress.onStage(1, 4, "Đang tìm điểm tham quan phù hợp tại " + destination + "...");
        for (int li = 0; li < legs.size(); li++) {
            TripLegs.Leg leg = legs.get(li);
            String legDest = leg.destination();
            UserPromptConstraints legConstraints = userConstraints;
            String legContext = "";
            if (multiLeg) {
                if (li == 0) {
                    legContext = "\nĐây là chặng 1 của chuyến " + TripLegs.label(legs) + ": chỉ chọn địa điểm ở "
                            + legDest + ".";
                } else {
                    String from = legs.get(li - 1).destination();
                    Transfer t = transferBetween(from, legDest);
                    transfers.put(leg.firstDay(), t);
                    legConstraints = startingFrom(userConstraints, leg.firstDay(), dayCount, t.end());
                    legContext = "\nĐây là chặng tiếp theo của chuyến " + TripLegs.label(legs)
                            + ": chỉ chọn địa điểm ở " + legDest + ". Sáng Ngày 1 của chặng này di chuyển từ "
                            + from + " sang " + legDest + ", nên bắt đầu tham quan từ " + t.end() + ".";
                }
            }
            String directive = legConstraints.toPromptDirective(leg.days(), null);
            String requestText = buildGenerationRequestText(form, legDest, leg.days(), leg.nights(), extraPrompt,
                    specialNeeds)
                    + legContext
                    + (specialDirective.isEmpty() ? "" : "\n" + specialDirective)
                    + (directive.isEmpty() ? "" : "\n" + directive);
            long legBudget = multiLeg ? Math.max(500_000L, budgetVnd * leg.days() / dayCount) : budgetVnd;
            String legCacheKey = (allowPlanCache && !multiLeg)
                    ? AiPlanCache.buildKey(legDest, leg.days(), legBudget, pace, specialCodes, form.getInterests())
                    : null;
            LegPlan lp = planLeg(leg, requestText, dest -> retrieveForCreate(dest, form, specialCodes, extraPrompt,
                    leg.days()), legConstraints, specialCodes, dayCount, nightCount, legBudget, pace,
                    legCacheKey, progress);
            usedRealAi &= lp.realAi();
            candidates.addAll(lp.candidates());
            mergedDays.addAll(lp.plan().days());
            if (planTitle == null) {
                planTitle = lp.plan().title();
                planSummary = lp.plan().summary();
            }
        }
        // the AI names only its own leg, so a two-destination trip keeps "Khám phá A –
        // B"
        AiItineraryPlan plan = new AiItineraryPlan(multiLeg ? null : planTitle, planSummary, mergedDays, null,
                List.of());
        String tripDestination = multiLeg ? limit(TripLegs.label(legs), 150) : destination;

        ensureCandidatePlacesInDb(candidates);
        Map<String, CandidatePlace> candidateById = indexCandidates(candidates);

        Trip trip = new Trip();
        trip.setOwnerId(userId);
        String defaultPrefix = "Khám phá " + tripDestination;
        // the form fills "Khám phá <first destination>" by itself; that is not a title
        // the user chose
        boolean hasCustomTitle = StringUtils.hasText(form.getTitle())
                && !form.getTitle().trim().equalsIgnoreCase(defaultPrefix)
                && !form.getTitle().trim().equalsIgnoreCase("Khám phá " + destination);
        trip.setTitle(hasCustomTitle ? form.getTitle().trim()
                : (StringUtils.hasText(plan.title()) ? limit(plan.title().trim(), 150) : defaultPrefix));
        String desc = StringUtils.hasText(form.getDescription()) ? form.getDescription().trim()
                : (StringUtils.hasText(plan.summary()) ? limit(plan.summary().trim(), 1000) : null);
        trip.setDescription(desc);
        trip.setDestination(tripDestination);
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
            if (multiLeg) {
                day.setDestination(limit(legOf(legs, dayNum).destination(), 150));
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

        progress.onStage(3, 4, "Đang xem giờ mở cửa và đường đi...");
        // Parallelize per-day coordinate resolution & road travel-time alignment across
        // multi-day trips
        if (builtDays.size() > 1) {
            builtDays.parallelStream().forEach(day -> {
                int dNum = day.getDayNumber() == null ? 1 : day.getDayNumber();
                String dayDest = day.destinationOr(destination);
                ensureActivityCoordinates(day, dayDest);
                LocalTime minDayStart = transfers.containsKey(dNum) ? transfers.get(dNum).end()
                        : userConstraints.earliestStartForDay(dNum, dayCount, null).orElse(null);
                alignDayActivitiesForTravelTime(day, dayDest, candidates, candidateById, minDayStart);
            });
        } else if (!builtDays.isEmpty()) {
            ItineraryDay day = builtDays.get(0);
            ensureActivityCoordinates(day, destination);
            LocalTime minDayStart = userConstraints.earliestStartForDay(1, dayCount, null).orElse(null);
            alignDayActivitiesForTravelTime(day, destination, candidates, candidateById, minDayStart);
        }
        builtDays.forEach(day -> capMealDurations(day, candidateById));
        for (ItineraryDay day : builtDays) {
            Transfer t = transfers.get((int) day.getDayNumber());
            if (t != null) {
                addTransferCard(day, t);
            }
        }
        progress.onStage(4, 4, "Đang chèn chặng ăn/nghỉ, chia ngân sách & lưu bản nháp...");
        applyOvernightLodgingContinuity(trip, userConstraints);
        finishPlan(trip, specialCodes, userConstraints, candidateById);
        // UC042 re-plans reuse the options ticked on the form
        trip.setAiOptions(SpecialRequestCatalog.joinCodes(specialCodes));

        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("Cancelled by user");
        }
        Trip saved = tripRepository.save(trip);
        permissionService.addOwner(saved.getId(), userId);

        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_GENERATE, saved.getId(),
                    "GEN:" + saved.getId() + ":" + System.nanoTime(),
                    "Tạo lịch trình AI " + dayCount + " ngày tại " + tripDestination);
        }

        // Automatically run UC043 Check Itinerary Feasibility (GBR-01) — asynchronously
        // after commit when executor is present
        Long savedTripId = saved.getId();
        if (aiTaskExecutor != null
                && org.springframework.transaction.support.TransactionSynchronizationManager
                        .isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            aiTaskExecutor.execute(() -> {
                                try {
                                    feasibilityService.check(savedTripId, userId, FeasibilityTriggerType.AI_GENERATE);
                                } catch (Exception ex) {
                                    log.warn("Async post-create feasibility check failed for trip {}: {}",
                                            savedTripId, ex.getMessage());
                                }
                            });
                        }
                    });
        } else {
            feasibilityService.check(savedTripId, userId, FeasibilityTriggerType.AI_GENERATE);
        }
        return savedTripId;
    }

    @Override
    @Transactional
    public RegeneratePreview previewRegenerate(Long tripId, Long userId, RegenerateForm form) {
        AiInputSafetyGuard.validateRegenerateInputs(form);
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
        String dayDest = destOf(trip, targetDay);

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
                dayDest,
                query,
                excludePlaceIds,
                regenCandidateLimit,
                System.nanoTime());

        if (rawCandidates.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }
        List<CandidatePlace> candidates = new ArrayList<>(PlanQualityGuard.cleanCandidates(
                regenConstraints.filterCandidates(rawCandidates), dayDest, 1));
        boolean dayRequiresOvernight = dayHasOvernightStay(trip, dayNumber);
        if (dayRequiresOvernight && (scope == RegenerateScope.ALL_DAY || scope == RegenerateScope.EVENING)) {
            appendLodgingCandidateIfNeeded(candidates, dayDest, dayNumber);
        }

        String directive = regenConstraints.toPromptDirective(trip.getDays().size(), dayNumber);
        List<String> regenCodes = storedCodes(trip);
        String codeDirective = SpecialRequestCatalog.toPromptDirective(regenCodes);
        String regenRequest = buildRegenerateRequest(trip, dayNumber, scope, form.getNote(), lockedDescriptions,
                dayRequiresOvernight)
                + (directive.isEmpty() ? "" : "\n" + directive)
                + (StringUtils.hasText(codeDirective) ? "\n" + codeDirective : "");
        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(regenRequest, dayDest, 1, remainingBudget, pace,
                    candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn(
                    "AI model regenerate timed out or unavailable for trip {} day {} {}, using grounded candidate planner: {}",
                    tripId, dayNumber, scope, e.getMessage());
            try {
                plan = AiPromptBuilder.buildGroundedFallbackPlan(
                        regenRequest, dayDest, 1, remainingBudget, pace, candidates, excludePlaceIds);
                mergeFallbackPlanPlacesIntoCandidates(plan, candidates, dayDest);
            } catch (Exception fallbackEx) {
                throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
            }
        }
        plan = regenConstraints.enforceOnPlan(plan, trip.getDays().size(), dayNumber, candidates);
        plan = PlanQualityGuard.enforce(plan, candidates, dayDest, List.of());
        plan = SpecialRequestCatalog.enforceOnPlan(plan, regenCodes, candidates, dayDest);
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, dayDest, trip.getDays().size(),
                effectiveNightCount(trip, trip.getDays().size()), regenConstraints, dayNumber, scope.name(), candidates,
                SpecialRequestCatalog.hasLongNoonRest(regenCodes), regenCodes,
                FeasibilityRules.maxActivitiesPerDay(pace));

        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("Cancelled by user");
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

        // DEF-105: a proposal that only repeats what is already there is not shown and not charged
        if (sameAsExisting(filteredProposed, actsInScope)) {
            throw new AiRuleException("AI chưa tìm được phương án nào khác cho " + scope.label().toLowerCase(Locale.ROOT)
                    + " của Ngày " + dayNumber + ". Bạn không bị trừ Xu; hãy ghi thêm yêu cầu rồi thử lại.");
        }
        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_REGENERATE, tripId,
                    "REGEN:" + tripId + ":" + dayNumber + ":" + scope.name() + ":" + System.nanoTime(),
                    "Làm lại Ngày " + dayNumber + " (" + scope.label() + ") bằng AI");
        }

        String json;
        try {
            json = MAPPER.writeValueAsString(filteredProposed);
        } catch (Exception e) {
            json = "[]";
        }
        rememberPreview(tripId, userId, json);
        return new RegeneratePreview(tripId, dayNumber, scope, form.getNote(), existingItems, filteredProposed, json);
    }

    private static boolean sameAsExisting(List<AiItineraryPlan.PlanActivity> proposed, List<Activity> existing) {
        Set<String> before = new HashSet<>();
        existing.stream().filter(a -> !a.isLocked())
                .forEach(a -> before.add(PlanQualityGuard.plain(a.getPlaceName()) + "@" + a.getStartTime()));
        return !proposed.isEmpty() && proposed.stream()
                .allMatch(p -> before.contains(PlanQualityGuard.plain(p.placeName()) + "@" + parseTimeSafe(p.startTime())));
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
        List<TripLegs.Leg> tripLegs = legsOf(trip);
        if (tripLegs.size() > 1) {
            return fullRegenerateByLegs(trip, userId, note, coinCost, orderedDays, numDays, tripLegs,
                    lockedPlaceIds, lockedSummary, remainingBudget, fullRegenConstraints, pace, query);
        }
        List<CandidatePlace> rawCandidates = candidateService.retrieveCandidates(
                trip.getDestination(), query, lockedPlaceIds,
                candidateCount(numDays), System.nanoTime());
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
        List<String> fullCodes = storedCodes(trip);
        String fullCodeDirective = SpecialRequestCatalog.toPromptDirective(fullCodes);
        if (StringUtils.hasText(fullCodeDirective)) {
            req.append("\n").append(fullCodeDirective);
        }

        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(req.toString(), trip.getDestination(), numDays, remainingBudget,
                    pace, candidates);
        } catch (AiServiceException e) {
            if (Thread.currentThread().isInterrupted()) {
                throw new java.util.concurrent.CancellationException("Cancelled by user");
            }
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
        plan = SpecialRequestCatalog.enforceOnPlan(plan, fullCodes, candidates, trip.getDestination());
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, trip.getDestination(), numDays, tripNights, fullRegenConstraints, null, "ALL_TRIP", candidates,
                SpecialRequestCatalog.hasLongNoonRest(fullCodes), fullCodes,
                FeasibilityRules.maxActivitiesPerDay(pace));
        return fullRegenTail(trip, userId, note, coinCost, orderedDays, numDays, plan, candidates, usedRealAi,
                fullRegenConstraints);
    }

    /**
     * UC042 whole trip on a two-destination trip: every leg is planned again in its
     * own area.
     */
    private RegeneratePreview fullRegenerateByLegs(Trip trip, Long userId, String note, int coinCost,
            List<ItineraryDay> orderedDays, int numDays,
            List<TripLegs.Leg> legs, Set<String> lockedPlaceIds,
            List<String> lockedSummary, long remainingBudget,
            UserPromptConstraints constraints, String pace, String query) {
        List<String> codes = storedCodes(trip);
        String codeDirective = SpecialRequestCatalog.toPromptDirective(codes);
        int tripNights = effectiveNightCount(trip, numDays);
        List<CandidatePlace> candidates = new ArrayList<>();
        List<AiItineraryPlan.PlanDay> merged = new ArrayList<>();
        boolean realAi = true;
        String title = null;
        for (int li = 0; li < legs.size(); li++) {
            TripLegs.Leg leg = legs.get(li);
            UserPromptConstraints legConstraints = constraints;
            StringBuilder req = new StringBuilder("Tạo lại lịch trình ").append(leg.days()).append(" ngày tại ")
                    .append(leg.destination()).append(" (chặng ").append(li + 1).append(" của chuyến ")
                    .append(TripLegs.label(legs)).append("): chỉ chọn địa điểm ở ").append(leg.destination());
            if (leg.nights() > 0) {
                req.append(". Ngày 1 đến Ngày ").append(Math.min(leg.days(), leg.nights()))
                        .append(" của chặng có đêm lưu trú, kết thúc ở khách sạn/nhà nghỉ");
            }
            if (li > 0) {
                Transfer t = transferBetween(legs.get(li - 1).destination(), leg.destination());
                legConstraints = startingFrom(constraints, leg.firstDay(), numDays, t.end());
                req.append(". Sáng Ngày 1 của chặng di chuyển từ ").append(t.from()).append(", bắt đầu tham quan từ ")
                        .append(t.end());
            }
            if (StringUtils.hasText(trip.getInterests())) {
                req.append(", sở thích: ").append(trip.getInterests().trim());
            }
            List<String> lockedHere = lockedSummary.stream()
                    .filter(s -> {
                        for (int d = leg.firstDay(); d <= leg.lastDay(); d++) {
                            if (s.startsWith("Ngày " + d + ":")) {
                                return true;
                            }
                        }
                        return false;
                    }).toList();
            if (!lockedHere.isEmpty()) {
                req.append(". Giữ nguyên và không trùng giờ với các điểm đã khóa: ")
                        .append(String.join("; ", lockedHere));
            }
            if (StringUtils.hasText(note)) {
                req.append(". Yêu cầu thêm: ").append(note.trim());
            }
            String directive = legConstraints.toPromptDirective(leg.days(), null);
            if (!directive.isEmpty()) {
                req.append("\n").append(directive);
            }
            if (StringUtils.hasText(codeDirective)) {
                req.append("\n").append(codeDirective);
            }
            long legBudget = Math.max(500_000L, remainingBudget * leg.days() / Math.max(1, numDays));
            LegPlan lp = planLeg(leg, req.toString(),
                    dest -> candidateService.retrieveCandidates(dest, query, lockedPlaceIds,
                            candidateCount(leg.days()), System.nanoTime()),
                    legConstraints, codes, numDays, tripNights, legBudget, pace);
            realAi &= lp.realAi();
            candidates.addAll(lp.candidates());
            merged.addAll(lp.plan().days());
            if (title == null) {
                title = lp.plan().title();
            }
        }
        AiItineraryPlan plan = new AiItineraryPlan(title, null, merged, null, List.of());
        return fullRegenTail(trip, userId, note, coinCost, orderedDays, numDays, plan, candidates, realAi, constraints);
    }

    private RegeneratePreview fullRegenTail(Trip trip, Long userId, String note, int coinCost,
            List<ItineraryDay> orderedDays, int numDays, AiItineraryPlan plan,
            List<CandidatePlace> candidates, boolean usedRealAi,
            UserPromptConstraints fullRegenConstraints) {
        if (Thread.currentThread().isInterrupted()) {
            throw new java.util.concurrent.CancellationException("Cancelled by user");
        }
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
        rememberPreview(trip.getId(), userId, json);
        return new RegeneratePreview(trip.getId(), 1, RegenerateScope.ALL_TRIP, note,
                flatExisting, flatProposed, json, dayComparisons);
    }

    @Override
    @Transactional
    public void applyRegenerate(Long tripId, Long userId, int dayNumber, RegenerateScope scope, String proposalJson) {
        Trip trip = editableTrip(tripId, userId);
        requireRememberedPreview(tripId, userId, proposalJson);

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
                ensureActivityCoordinates(d, destOf(trip, d));
                alignDayActivitiesForTravelTime(d, destOf(trip, d), List.of(), Map.of());
                assertDayHasNoOverlapOrInversion(d);
            }
            applyOvernightLodgingContinuity(trip);
            finishPlan(trip, storedCodes(trip), UserPromptConstraints.NONE, Map.of());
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
        // activities and out-of-scope activities. DEF-92: a part proposal usually holds sights only, so the
        // meal / overnight cards of that part (lunch is at 12:00, inside "Buổi chiều") stay unless the proposal
        // brings its own card.
        boolean proposalHasCards = proposed.stream()
                .anyMatch(pa -> activityTypeOf(pa.placeId()) == ActivityType.MEAL
                        || activityTypeOf(pa.placeId()) == ActivityType.STAY);
        List<Activity> current = new ArrayList<>(targetDay.getActivities());
        for (Activity a : current) {
            boolean card = a.getActivityType() == ActivityType.MEAL || a.getActivityType() == ActivityType.STAY;
            if (!a.isLocked() && scope.includes(a.getStartTime()) && (proposalHasCards || !card)) {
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

        ensureActivityCoordinates(targetDay, destOf(trip, targetDay));
        alignDayActivitiesForTravelTime(targetDay, destOf(trip, targetDay), List.of(), Map.of());
        applyOvernightLodgingContinuity(trip);
        finishPlan(trip, storedCodes(trip), UserPromptConstraints.NONE, Map.of());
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
        boolean[] usedAi = new boolean[1];   // DEF-93: coins only when the AI really answered (BR-36)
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
                    trip, target, dayNum, prevLoc, issueRule, issueDesc, usedPlaceIds, 5, usedAi);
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
                                    trip, act, dayNum, prevLoc, issue.rule(), issue.message(), usedPlaceIds, 3, usedAi);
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
        if (aiCoinService != null && usedAi[0] && !suggestions.isEmpty()) {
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
            String card = slotKindOfCard(act);
            act.setPlaceId(chosen.suggestedPlaceId());
            if (card != null) {
                // DEF-97: a meal / hotel card stays one ("Ăn trưa – Quán …")
                boolean hotel = "LODGING".equals(card);
                act.setActivityType(hotel ? ActivityType.STAY : ActivityType.MEAL);
                act.setPlaceName(limit(hotel ? chosen.suggestedPlaceName()
                        : cardPrefix(card) + " – " + chosen.suggestedPlaceName(), 200));
            } else {
                act.setActivityType(
                        StringUtils.hasText(chosen.suggestedPlaceId()) ? ActivityType.PLACE : ActivityType.CUSTOM);
                act.setPlaceName(chosen.suggestedPlaceName());
            }
            if (StringUtils.hasText(chosen.suggestedAddress())) {
                act.setAddress(chosen.suggestedAddress());
            }
            LatLng destCenter = com.vietmate.place.client.PlacesClient
                    .knownDestinationCenter(destOf(trip, act.getDay()));
            Double lat = chosen.latitude();
            Double lng = chosen.longitude();
            if (lat != null && lng != null && destCenter != null
                    && destCenter.haversineKm(new LatLng(lat, lng)) > 70.0) {
                lat = null;
                lng = null;
            }
            if (lat == null || lng == null) {
                LatLng fallback = com.vietmate.place.client.PlacesClient
                        .fallbackCoordinateInDestination(destOf(trip, act.getDay()), act.getPlaceName());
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
            if ("LODGING".equals(card)) {
                // one hotel for the whole stay in the same area, like the hotel picker does
                for (ItineraryDay other : otherLodgingDays(trip, act.getDay())) {
                    unlockedLodgingCards(other).forEach(c -> copyLodging(act, c));
                }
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
            alignDayActivitiesForTravelTime(nextDay, destOf(trip, nextDay), List.of(), Map.of());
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
        if (chosen.isReplacePlace()) {
            closeTravelGaps(act.getDay());   // same travel times as the check that follows
        }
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
            int maxCount,
            boolean[] usedAi) {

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

        LatLng destCenter = com.vietmate.place.client.PlacesClient
                .knownDestinationCenter(destOf(trip, target.getDay()));
        if (searchNear != null && destCenter != null && searchNear.haversineKm(destCenter) > 70.0) {
            searchNear = destCenter;
        }

        // DEF-97: a meal card gets eating places, a hotel card gets hotels, a sight gets places that are open then
        String card = slotKindOfCard(target);
        String dest = destOf(trip, target.getDay());
        LatLng around = searchNear != null ? searchNear : destCenter;
        List<CandidatePlace> nearby;
        if ("LODGING".equals(card)) {
            List<CandidatePlace> hotels = candidateService.findNearbyLodgingOptions(dest, around,
                    CandidatePlace.areaOf(target.getAddress()), usedPlaceIds, 20);
            nearby = around == null ? hotels : withinRadius(hotels, around, STAY_RADIUS_KM, STAY_RADIUS_WIDE_KM, dest);
        } else if (card != null) {
            List<CandidatePlace> meals = candidateService.findNearbyMealOptions(dest, around, card, usedPlaceIds, 20);
            nearby = around == null ? meals : withinRadius(meals, around, MEAL_RADIUS_KM, MEAL_RADIUS_WIDE_KM, dest);
        } else {
            nearby = candidateService.findNearbyAlternatives(dest, target.getPlaceName(), placeType, searchNear,
                    usedPlaceIds, 24).stream().filter(cp -> fitsTimeOf(cp, target)).toList();
            List<CandidatePlace> distinct = new ArrayList<>();
            for (CandidatePlace cp : nearby) {
                if (distinct.size() < 8 && distinct.stream().noneMatch(k -> PlanQualityGuard.sameSightOtherName(k, cp))) {
                    distinct.add(cp);
                }
            }
            nearby = distinct;
        }

        if (nearby.isEmpty()) {
            return List.of();
        }
        ensureCandidatePlacesInDb(nearby);
        Map<String, CandidatePlace> byId = indexCandidates(nearby);

        List<AiModelClient.RankedAlternative> ranked = List.of();
        if (aiModelClient.isConfigured()) {
            try {
                ranked = aiModelClient.rankAlternatives(
                        destOf(trip, target.getDay()), target.getPlaceName(),
                        issueDesc + (target.getStartTime() == null || target.getEndTime() == null ? ""
                                : " Khung giờ ghé: " + target.getStartTime() + " – " + target.getEndTime()
                                        + ", lý do phải hợp với khung giờ này"),
                        nearby, maxCount);
                usedAi[0] |= ranked.stream().anyMatch(r -> byId.containsKey(r.placeId()));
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
            // the AI only ranks and explains: prices come from the data, and for a restaurant or a hotel it knows
            // nothing but the name, so the reason is the distance instead of an invented "giá hợp lý, an ninh tốt"
            out.add(toFixSuggestion(target, dayNum, issueRule, cp, prevLoc, replacementCost(trip, target, card, cp),
                    card != null || !StringUtils.hasText(ra.reason()) ? factualReason(cp, prevLoc, dest) : ra.reason(),
                    idx++));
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
                out.add(toFixSuggestion(target, dayNum, issueRule, cp, prevLoc, replacementCost(trip, target, card, cp),
                        factualReason(cp, prevLoc, dest), idx++));
            }
        }
        return out;
    }

    /** A meal / hotel card keeps its price range; a sight costs its ticket for the whole group (0 when unknown). */
    private static BigDecimal replacementCost(Trip trip, Activity target, String card, CandidatePlace cp) {
        if (card != null) {
            return target.getEstimatedCost();
        }
        return cp.ticketPrice() == null || cp.ticketPrice().signum() <= 0 ? BigDecimal.ZERO
                : cp.ticketPrice().multiply(
                        BigDecimal.valueOf(Math.max(1, trip.getPartySize() == null ? 1 : trip.getPartySize())));
    }

    private static String factualReason(CandidatePlace cp, LatLng prevLoc, String destination) {
        String type = StringUtils.hasText(cp.typeLabel()) ? cp.typeLabel() : "địa điểm";
        StringBuilder sb = new StringBuilder(type.substring(0, 1).toUpperCase(Locale.ROOT)).append(type.substring(1));
        if (prevLoc != null && cp.latitude() != null && cp.longitude() != null) {
            double km = Math.round(prevLoc.haversineKm(new LatLng(cp.latitude(), cp.longitude())) * 10.0) / 10.0;
            sb.append(", cách điểm trước khoảng ").append(km).append(" km");
        } else {
            sb.append(" ở ").append(destination);
        }
        if (StringUtils.hasText(cp.openHours()) && !cp.isLodging()) {
            sb.append(", mở cửa ").append(cp.openHours());
        }
        return sb.append('.').toString();
    }

    /** True when the place can be visited at the time of the activity it would replace. */
    static boolean fitsTimeOf(CandidatePlace cp, Activity target) {
        LocalTime start = target.getStartTime();
        LocalTime end = target.getEndTime();
        if (start == null || end == null) {
            return true;
        }
        if (cp.isLodging() || SightTiming.isFullDay(cp.placeTypeCode(), cp.name())
                || !SightTiming.isOpenOnDate(cp.name(), target.getDay() == null ? null : target.getDay().getDate())) {
            return false;
        }
        if (!start.isBefore(SightTiming.EVENING_FROM) ? !SightTiming.eveningOk(cp.placeTypeCode(), cp.name(), cp.openHours())
                : SightTiming.eveningOnly(cp.name(), cp.openHours()) && start.isBefore(LocalTime.of(16, 0))) {
            return false;
        }
        LocalTime[] oc = SightTiming.openClose(cp.openHours());
        return oc == null || !oc[1].isAfter(oc[0]) || (!start.isBefore(oc[0]) && !end.isAfter(oc[1]));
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
        Double rating = cp.rating() != null ? cp.rating().doubleValue() : null;   // DEF-98: no invented stars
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

    /**
     * A meal stop never takes a whole sightseeing slot: at most
     * {@value PlanQualityGuard#MEAL_MAX_MINUTES} minutes.
     */
    private static void capMealDurations(ItineraryDay day, Map<String, CandidatePlace> candidateById) {
        for (Activity a : day.getActivities()) {
            if (a.isLocked() || a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            CandidatePlace cp = a.getPlaceId() == null ? null : candidateById.get(a.getPlaceId());
            // Cap cafe sightseeing stops to 45 minutes so a coffee shop never consumes a
            // whole morning session
            if (!FinalPlanValidator.isCard(a)
                    && PlanQualityGuard.looksLikeCafe(cp, a.getPlaceName(), cp == null ? null : cp.placeTypeCode())) {
                LocalTime cafeCap = a.getStartTime().plusMinutes(PlanQualityGuard.CAFE_MAX_MINUTES);
                if (a.getEndTime().isAfter(cafeCap) && cafeCap.isAfter(a.getStartTime())) {
                    a.setEndTime(cafeCap);
                }
                continue;
            }
            // a known sight is never a meal, even when its note says "ăn trưa ngay trong
            // khu" (Tràng An was cut
            // from a whole day to 60 minutes by the word "ăn trưa")
            boolean knownSight = (cp != null && !cp.isRestaurant())
                    || SightTiming.isFullDay(cp == null ? null : cp.placeTypeCode(), a.getPlaceName());
            boolean meal = !knownSight
                    && ((cp != null && cp.isRestaurant()) || FeasibilityServiceImpl.isMealActivity(a, null));
            // Preserve 12:00 – 14:00 (120 minutes) when long_noon_rest created "Ăn trưa &
            // nghỉ ngơi..."
            boolean isLongNoonRestCard = FixedSlotScheduleHelper.PENDING_MEAL_LUNCH.equals(a.getPlaceId())
                    && ((a.getPlaceName() != null && a.getPlaceName().contains("nghỉ ngơi"))
                            || (a.getReason() != null && a.getReason().contains("nghỉ trưa dài")));
            int maxMealMinutes = isLongNoonRestCard ? 120 : PlanQualityGuard.MEAL_MAX_MINUTES;
            LocalTime cap = a.getStartTime().plusMinutes(maxMealMinutes);
            if (meal && a.getEndTime().isAfter(cap) && cap.isAfter(a.getStartTime())) {
                a.setEndTime(cap);
            }
        }
    }

    /**
     * Names of the places that stay when one day (or part of it) is regenerated:
     * every place of the other days and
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

    /**
     * Names of locked activities, which stay in place when the whole trip is
     * regenerated.
     */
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
        a.setActivityType(activityTypeOf(pa.placeId()));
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

    /**
     * Last step of every AI plan (create, re-plan, apply): the final rule check of
     * each day
     * ({@link FinalPlanValidator}) and then the estimated price ranges of the meal
     * / overnight cards.
     */
    void finishPlan(Trip trip, java.util.Collection<String> codes, UserPromptConstraints constraints,
            Map<String, CandidatePlace> candidateById) {
        UserPromptConstraints eff = constraints == null ? UserPromptConstraints.NONE : constraints;
        java.util.Collection<String> c = codes == null ? List.of() : codes;
        applySpecialRequestPostRules(trip, c, candidateById);
        int total = trip.getDays().size();
        boolean lateNight = c.contains(SpecialRequestCatalog.LATE_NIGHT);
        for (ItineraryDay d : trip.getDays()) {
            int n = d.getDayNumber() == null ? 1 : d.getDayNumber();
            LocalTime limit = eff.latestEndForDay(n, total, null)
                    .orElse(lateNight ? SightTiming.LATE_NIGHT_END : SightTiming.DAY_END);
            for (String note : FinalPlanValidator.validateDay(d, limit, a -> factsOf(a, candidateById))) {
                log.info("Trip {} day {}: {}", trip.getId(), n, note);
            }
            closeTravelGaps(d);
        }
        applyCardCosts(trip, c);
    }

    /** Shortest visit left when a stop is cut to make room for the way to the next one. */
    private static final int MIN_VISIT = 30;

    /**
     * DEF-102: after the cards are back at their fixed times the way before or after a meal can be too short.
     * Uses the same travel times as the feasibility check, so a saved AI plan does not start with an error:
     * the visit before the gap ends earlier, or the visit after it starts later. Cards and locked stops stay.
     */
    void closeTravelGaps(ItineraryDay day) {
        if (routesClient == null) {
            return;
        }
        List<Activity> acts = sortedActivities(day);
        for (int i = 1; i < acts.size(); i++) {
            Activity prev = acts.get(i - 1);
            Activity cur = acts.get(i);
            LatLng from = locOf(prev);
            LatLng to = locOf(cur);
            if (from == null || to == null || from.equals(to) || prev.getEndTime() == null || prev.getStartTime() == null
                    || cur.getStartTime() == null || cur.getEndTime() == null) {
                continue;
            }
            int need;
            try {
                var minutes = routesClient.travelMinutes(from, to, TravelMode.DRIVE);
                if (minutes == null || minutes.isEmpty()) {
                    continue;
                }
                need = minutes.getAsInt();
            } catch (RuntimeException e) {
                continue;   // the map does not answer for this leg: the check reports it as "not checked"
            }
            int missing = need - (int) Duration.between(prev.getEndTime(), cur.getStartTime()).toMinutes();
            if (missing <= 0) {
                continue;
            }
            int curLen = (int) Duration.between(cur.getStartTime(), cur.getEndTime()).toMinutes();
            int prevLen = (int) Duration.between(prev.getStartTime(), prev.getEndTime()).toMinutes();
            boolean curVisit = !cur.isLocked() && !FinalPlanValidator.isCard(cur);
            boolean prevVisit = !prev.isLocked() && !FinalPlanValidator.isCard(prev);
            if (curVisit && curLen - missing >= MIN_VISIT) {
                cur.setStartTime(cur.getStartTime().plusMinutes(missing));
            } else if (prevVisit && prevLen - missing >= (isMorningDeparture(prev) ? 10 : MIN_VISIT)) {
                prev.setEndTime(prev.getEndTime().minusMinutes(missing));
            } else if (!cur.isLocked()) {
                LocalTime newEnd = cur.getEndTime().plusMinutes(missing);
                LocalTime nextStart = i + 1 < acts.size() ? acts.get(i + 1).getStartTime() : LocalTime.of(23, 55);
                if (nextStart != null && newEnd.isAfter(cur.getEndTime()) && !newEnd.isAfter(nextStart)) {
                    cur.setStartTime(cur.getStartTime().plusMinutes(missing));
                    cur.setEndTime(newEnd);
                }
            }
        }
    }

    /**
     * Enforces post-schedule rules for the 6 special-request codes (A5):
     * {@code late_night} (>= 8h rest, next day starts >= 09:30),
     * {@code avoid_noon_sun} (indoor or shifted outside 11:00 – 15:00),
     * {@code sunrise_sunset} (scenic stop aligned/annotated for sunrise or sunset),
     * {@code checkout} (final day 12:00 check-out reminder),
     * and {@code dress_code} (modest attire note on spiritual stops).
     */
    private void applySpecialRequestPostRules(
            Trip trip,
            java.util.Collection<String> codes,
            Map<String, CandidatePlace> candidateById) {
        if (trip == null || trip.getDays().isEmpty() || codes == null || codes.isEmpty()) {
            return;
        }
        Set<String> set = new HashSet<>(SpecialRequestCatalog.normalizeLenient(codes));
        if (set.isEmpty()) {
            return;
        }
        List<ItineraryDay> orderedDays = new ArrayList<>(trip.getDays());
        orderedDays.sort(Comparator.comparingInt(d -> d.getDayNumber() == null ? 1 : d.getDayNumber()));
        int totalDays = orderedDays.size();
        int nights = effectiveNightCount(trip, totalDays);

        // 1. late_night: Day d+1 must be at least 8 hours after Day d ended, starting
        // no earlier than 09:30
        if (set.contains(SpecialRequestCatalog.LATE_NIGHT) && totalDays >= 2) {
            for (int i = 1; i < totalDays; i++) {
                ItineraryDay prevDay = orderedDays.get(i - 1);
                ItineraryDay currDay = orderedDays.get(i);
                LocalTime prevEnd = prevDay.getActivities().stream()
                        .map(Activity::getEndTime)
                        .filter(java.util.Objects::nonNull)
                        .max(LocalTime::compareTo)
                        .orElse(LocalTime.of(22, 0));
                int prevEndMin = prevEnd.getHour() * 60 + prevEnd.getMinute();
                int reqStartMin = Math.max(9 * 60 + 30, (prevEndMin + 8 * 60) - 24 * 60);
                LocalTime minNextStart = LocalTime.of(reqStartMin / 60, reqStartMin % 60);

                boolean hasEarlyLockedTransfer = currDay.getActivities().stream()
                        .anyMatch(a -> a.isLocked() && TripLegs.isTransferCard(a.getPlaceName()));
                if (hasEarlyLockedTransfer) {
                    continue;
                }
                List<Activity> acts = sortedActivities(currDay);
                for (Activity a : acts) {
                    if (a.isLocked() || a.getStartTime() == null) {
                        continue;
                    }
                    // Drop early 07:30 breakfast or early hotel departure before 09:30 so guests
                    // sleep in
                    if (FixedSlotScheduleHelper.PENDING_MEAL_BREAKFAST.equals(a.getPlaceId())
                            || ("BREAKFAST".equals(slotKindOfCard(a)) && a.getStartTime().isBefore(minNextStart))
                            || (FeasibilityServiceImpl.isRestActivity(a, null)
                                    && a.getStartTime().isBefore(minNextStart))) {
                        currDay.getActivities().remove(a);
                    }
                }
                List<Activity> remaining = sortedActivities(currDay);
                int cursorMin = reqStartMin;
                for (Activity a : remaining) {
                    if (a.isLocked() || a.getStartTime() == null || a.getEndTime() == null) {
                        if (a.getEndTime() != null) {
                            cursorMin = Math.max(cursorMin,
                                    a.getEndTime().getHour() * 60 + a.getEndTime().getMinute() + 15);
                        }
                        continue;
                    }
                    int st = a.getStartTime().getHour() * 60 + a.getStartTime().getMinute();
                    int et = a.getEndTime().getHour() * 60 + a.getEndTime().getMinute();
                    if (st >= 12 * 60) {
                        break;
                    }
                    int dur = Math.max(40, et - st);
                    if (st < cursorMin) {
                        int newSt = cursorMin;
                        if (newSt >= 11 * 60 + 25) {
                            // Second morning sight no longer fits before 12:00 lunch
                            if (!FinalPlanValidator.isCard(a)) {
                                currDay.getActivities().remove(a);
                            }
                            continue;
                        }
                        int newEt = Math.min(11 * 60 + 50, newSt + dur);
                        a.setStartTime(LocalTime.of(newSt / 60, newSt % 60));
                        a.setEndTime(LocalTime.of(newEt / 60, newEt % 60));
                        cursorMin = newEt + 15;
                    } else {
                        cursorMin = et + 15;
                    }
                }
                renumberDaySequences(currDay);
            }
        }

        // Collect all used place IDs across trip for safe replacements
        Set<String> usedIds = collectUsedPlaceIds(trip);

        // 2. avoid_noon_sun: between 11:00 and 15:00, swap outdoor sights with indoor
        // sights or shift to >= 15:00
        if (set.contains(SpecialRequestCatalog.AVOID_NOON_SUN)) {
            for (ItineraryDay day : orderedDays) {
                String dayDest = destOf(trip, day);
                List<Activity> acts = sortedActivities(day);
                for (Activity a : acts) {
                    if (!isRegularSight(a) || a.isLocked() || a.getStartTime() == null || a.getEndTime() == null
                            || SightTiming.isFullDay(null, a.getPlaceName())) {
                        continue;
                    }
                    boolean inNoonSun = a.getStartTime().isBefore(LocalTime.of(14, 45))
                            && a.getEndTime().isAfter(LocalTime.of(11, 30));
                    if (!inNoonSun || isIndoorActivity(a, candidateById)) {
                        continue;
                    }
                    // 2a. Try swapping places with an indoor sight outside 11:00 - 15:00 in the
                    // same day
                    Activity indoorOutsideNoon = acts.stream()
                            .filter(other -> other != a && isRegularSight(other) && !other.isLocked()
                                    && other.getStartTime() != null && other.getEndTime() != null
                                    && !(other.getStartTime().isBefore(LocalTime.of(14, 45))
                                            && other.getEndTime().isAfter(LocalTime.of(11, 30)))
                                    && isIndoorActivity(other, candidateById))
                            .findFirst()
                            .orElse(null);
                    if (indoorOutsideNoon != null) {
                        swapActivityPlaces(a, indoorOutsideNoon);
                        appendActivityReason(a, "Chuyển điểm trong nhà vào khung 11:00 – 15:00 để tránh nắng gắt.");
                        continue;
                    }
                    // 2b. Try replacing with an unused indoor candidate in the same destination
                    CandidatePlace indoorCand = candidateById == null ? null
                            : candidateById.values().stream()
                                    .filter(c -> !c.isRestaurant() && !c.isLodging() && !usedIds.contains(c.placeId()))
                                    .filter(c -> !PlanQualityGuard.isAdministrativeName(c.name(), dayDest))
                                    .filter(c -> com.vietmate.ai.service.PlaceMetadataExtractor.fromCandidate(c)
                                            .hasAttribute("indoor"))
                                    .findFirst()
                                    .orElse(null);
                    if (indoorCand != null) {
                        a.setPlaceId(indoorCand.placeId());
                        a.setPlaceName(limit(indoorCand.name(), 200));
                        a.setAddress(limit(indoorCand.address(), 300));
                        if (indoorCand.latitude() != null && indoorCand.longitude() != null) {
                            a.setLatitude(BigDecimal.valueOf(indoorCand.latitude()).setScale(7, RoundingMode.HALF_UP));
                            a.setLongitude(
                                    BigDecimal.valueOf(indoorCand.longitude()).setScale(7, RoundingMode.HALF_UP));
                        }
                        a.setEstimatedCost(
                                indoorCand.ticketPrice() != null ? indoorCand.ticketPrice() : BigDecimal.ZERO);
                        a.setReason("Chọn điểm tham quan trong nhà khung 11:00 – 15:00 để tránh nắng gắt.");
                        usedIds.add(indoorCand.placeId());
                        continue;
                    }
                    // 2c. If starting in early afternoon (13:00 - 14:45) and 15:00 - 18:00 is free,
                    // shift to 15:00
                    if (!a.getStartTime().isBefore(LocalTime.of(13, 0))) {
                        boolean hasLaterAfternoonSight = acts.stream()
                                .anyMatch(other -> other != a && isRegularSight(other)
                                        && other.getStartTime() != null
                                        && !other.getStartTime().isBefore(a.getEndTime())
                                        && other.getStartTime().isBefore(LocalTime.of(18, 15)));
                        if (!hasLaterAfternoonSight) {
                            long dur = Math.min(150,
                                    Math.max(45, Duration.between(a.getStartTime(), a.getEndTime()).toMinutes()));
                            a.setStartTime(LocalTime.of(15, 0));
                            a.setEndTime(LocalTime.of(15, 0).plusMinutes(Math.min(dur, 180)));
                            appendActivityReason(a, "Lùi sang sau 15:00 để tránh nắng gắt buổi trưa.");
                        }
                    }
                }
            }
        }

        // 3. sunrise_sunset: ensure scenic stop is annotated & aligned to sunset (16:30
        // – 18:00) or sunrise when free
        if (set.contains(SpecialRequestCatalog.SUNRISE_SUNSET)) {
            Activity bestScenic = null;
            ItineraryDay bestDay = null;
            for (ItineraryDay day : orderedDays) {
                for (Activity a : sortedActivities(day)) {
                    if (isRegularSight(a) && isScenicActivity(a, candidateById)) {
                        bestScenic = a;
                        bestDay = day;
                        if (a.getStartTime() != null && !a.getStartTime().isBefore(LocalTime.of(15, 0))
                                && a.getStartTime().isBefore(LocalTime.of(18, 0))) {
                            break;
                        }
                    }
                }
            }
            if (bestScenic != null && bestDay != null) {
                appendActivityReason(bestScenic, SpecialRequestCatalog.SUNRISE_SUNSET_NOTE);
                if (!bestScenic.isLocked() && bestScenic.getStartTime() != null && bestScenic.getEndTime() != null
                        && !bestScenic.getStartTime().isBefore(LocalTime.of(13, 0))
                        && bestScenic.getEndTime().isBefore(LocalTime.of(16, 45))) {
                    Activity target = bestScenic;
                    boolean freeSunsetSlot = bestDay.getActivities().stream()
                            .noneMatch(o -> o != target && o.getStartTime() != null && o.getEndTime() != null
                                    && o.getStartTime().isBefore(LocalTime.of(18, 0))
                                    && o.getEndTime().isAfter(LocalTime.of(16, 30)));
                    if (freeSunsetSlot) {
                        bestScenic.setStartTime(LocalTime.of(16, 30));
                        bestScenic.setEndTime(LocalTime.of(18, 0));
                        renumberDaySequences(bestDay);
                    }
                }
            }
        }

        // 4. checkout: on the final day (when nights > 0), add 12:00 check-out reminder
        if (set.contains(SpecialRequestCatalog.CHECKOUT) && nights > 0 && !orderedDays.isEmpty()) {
            ItineraryDay finalDay = orderedDays.get(totalDays - 1);
            String curNote = finalDay.getNote() == null ? "" : finalDay.getNote().trim();
            if (!curNote.contains("12:00")) {
                finalDay.setNote(limit(curNote.isEmpty()
                        ? SpecialRequestCatalog.CHECKOUT_NOTE
                        : curNote + " • Trả phòng trước 12:00", 500));
            }
            List<Activity> finalActs = sortedActivities(finalDay);
            Activity reminderTarget = finalActs.stream()
                    .filter(a -> "LUNCH".equals(slotKindOfCard(a)))
                    .findFirst()
                    .orElseGet(() -> finalActs.stream()
                            .filter(a -> a.getStartTime() != null && !a.getStartTime().isAfter(LocalTime.of(12, 30)))
                            .reduce((first, second) -> second)
                            .orElse(finalActs.isEmpty() ? null : finalActs.get(0)));
            if (reminderTarget != null) {
                appendActivityReason(reminderTarget, SpecialRequestCatalog.CHECKOUT_NOTE);
            }
        }

        // 5. dress_code: remind modest attire on every spiritual/religious stop
        if (set.contains(SpecialRequestCatalog.DRESS_CODE)) {
            for (ItineraryDay day : orderedDays) {
                for (Activity a : day.getActivities()) {
                    if (!FinalPlanValidator.isCard(a) && isSpiritualActivity(a, candidateById)) {
                        appendActivityReason(a, SpecialRequestCatalog.DRESS_CODE_NOTE);
                    }
                }
            }
        }
    }

    private static boolean isRegularSight(Activity a) {
        return a != null
                && !FinalPlanValidator.isCard(a)
                && !TripLegs.isTransferCard(a.getPlaceName())
                && !(a.getPlaceName() != null && a.getPlaceName().startsWith("Khởi hành từ "))
                && !FeasibilityServiceImpl.isRestActivity(a, null);
    }

    private boolean isIndoorActivity(Activity a, Map<String, CandidatePlace> candidateById) {
        CandidatePlace cp = (a.getPlaceId() != null && candidateById != null) ? candidateById.get(a.getPlaceId())
                : null;
        String type = cp != null ? cp.placeTypeCode() : factsOf(a, candidateById).placeType();
        return com.vietmate.ai.service.PlaceMetadataExtractor
                .fromNameAndType(a.getPlaceName(), type, a.getAddress())
                .hasAttribute("indoor");
    }

    private boolean isScenicActivity(Activity a, Map<String, CandidatePlace> candidateById) {
        CandidatePlace cp = (a.getPlaceId() != null && candidateById != null) ? candidateById.get(a.getPlaceId())
                : null;
        String type = cp != null ? cp.placeTypeCode() : factsOf(a, candidateById).placeType();
        return com.vietmate.ai.service.PlaceMetadataExtractor
                .fromNameAndType(a.getPlaceName(), type, a.getAddress())
                .hasAttribute("scenic_photo");
    }

    private boolean isSpiritualActivity(Activity a, Map<String, CandidatePlace> candidateById) {
        CandidatePlace cp = (a.getPlaceId() != null && candidateById != null) ? candidateById.get(a.getPlaceId())
                : null;
        String type = cp != null ? cp.placeTypeCode() : factsOf(a, candidateById).placeType();
        return SpecialRequestCatalog.isSpiritualPlace(type, a.getPlaceName());
    }

    private static void swapActivityPlaces(Activity a, Activity b) {
        String pId = a.getPlaceId();
        String pName = a.getPlaceName();
        String addr = a.getAddress();
        BigDecimal lat = a.getLatitude();
        BigDecimal lng = a.getLongitude();
        BigDecimal cost = a.getEstimatedCost();
        String reason = a.getReason();

        a.setPlaceId(b.getPlaceId());
        a.setPlaceName(b.getPlaceName());
        a.setAddress(b.getAddress());
        a.setLatitude(b.getLatitude());
        a.setLongitude(b.getLongitude());
        a.setEstimatedCost(b.getEstimatedCost());
        a.setReason(b.getReason());

        b.setPlaceId(pId);
        b.setPlaceName(pName);
        b.setAddress(addr);
        b.setLatitude(lat);
        b.setLongitude(lng);
        b.setEstimatedCost(cost);
        b.setReason(reason);
    }

    private static void appendActivityReason(Activity a, String note) {
        String cur = a.getReason() == null ? "" : a.getReason().trim();
        if (cur.contains(note)) {
            return;
        }
        String merged = cur.isEmpty() ? note : (cur.endsWith(".") ? cur + " " + note : cur + ". " + note);
        a.setReason(limit(merged, 500));
    }

    /**
     * Last AI proposal shown to each owner (UC042): "Áp dụng" accepts only this
     * exact proposal (BR-04).
     */
    private final Map<String, String> previews = new java.util.concurrent.ConcurrentHashMap<>();

    /** Keeps the proposal just shown (public for the unit tests of apply). */
    public void rememberPreview(Long tripId, Long userId, String json) {
        previews.put(tripId + ":" + userId, json == null ? "" : json.trim());
    }

    /**
     * The proposal sent back by the page must be the one this server produced, so
     * no place outside the
     * candidate list can be saved by editing the form. A server restart drops the
     * proposal: re-plan again.
     */
    void requireRememberedPreview(Long tripId, Long userId, String proposalJson) {
        String expected = previews.get(tripId + ":" + userId);
        if (expected == null || proposalJson == null || !expected.equals(proposalJson.trim())) {
            throw new AiRuleException(
                    "Phương án này đã cũ hoặc không còn hợp lệ. Vui lòng tạo phương án mới rồi áp dụng.");
        }
        previews.remove(tripId + ":" + userId);
    }

    /**
     * Options ticked on the AI form when the trip was created (trips.ai_options),
     * reused by UC042.
     */
    static List<String> storedCodes(Trip trip) {
        return SpecialRequestCatalog.splitCodes(trip.getAiOptions());
    }

    private FinalPlanValidator.PlaceFacts factsOf(Activity a, Map<String, CandidatePlace> candidateById) {
        if (!StringUtils.hasText(a.getPlaceId())) {
            return new FinalPlanValidator.PlaceFacts(null, null);
        }
        CandidatePlace cp = candidateById == null ? null : candidateById.get(a.getPlaceId());
        if (cp != null && StringUtils.hasText(cp.openHours())) {
            return new FinalPlanValidator.PlaceFacts(cp.placeTypeCode(), cp.openHours());
        }
        try {
            return placeRepository.findByGooglePlaceId(a.getPlaceId())
                    .map(p -> new FinalPlanValidator.PlaceFacts(p.getPlaceType(), StringUtils.hasText(p.getOpeningHours())
                            ? p.getOpeningHours() : hoursOfSameSight(p)))
                    .orElse(new FinalPlanValidator.PlaceFacts(null, null));
        } catch (RuntimeException e) {
            return new FinalPlanValidator.PlaceFacts(null, null);
        }
    }

    /** Opening hours of another row of the same sight in the same province (checked data next to an old seed row). */
    private String hoursOfSameSight(com.vietmate.place.entity.Place p) {
        if (!StringUtils.hasText(p.getProvince()) || !StringUtils.hasText(p.getName())) {
            return null;
        }
        List<com.vietmate.place.entity.Place> same = placeRepository.findByProvinceAndNameIgnoreCase(p.getProvince(), p.getName());
        return same == null ? null : same.stream().map(com.vietmate.place.entity.Place::getOpeningHours)
                .filter(StringUtils::hasText).findFirst().orElse(null);
    }

    /**
     * Estimated price of each meal / overnight card from the budget per person
     * (TripCostEstimator: tickets
     * first, then 40 % lodging, 45 % meals, 15 % reserve). A card the owner priced
     * himself keeps its price.
     */
    void applyCardCosts(Trip trip, java.util.Collection<String> codes) {
        if (costEstimator == null || trip.getDays().isEmpty()) {
            return;
        }
        int party = trip.getPartySize() == null ? 1 : Math.max(1, trip.getPartySize().intValue());
        int days = trip.getDays().size();
        int nights = trip.getNightCount() != null ? trip.getNightCount() : Math.max(0, days - 1);
        long budgetPerPerson = trip.getBudgetMax() != null ? trip.getBudgetMax().longValue()
                : (trip.getBudget() != null ? trip.getBudget().longValue() / party : 0L);
        long tickets = 0L;
        Set<Integer> noBreakfast = new HashSet<>();
        for (ItineraryDay d : trip.getDays()) {
            boolean breakfast = false;
            for (Activity a : d.getActivities()) {
                if (FinalPlanValidator.isCard(a)) {
                    breakfast |= "BREAKFAST".equals(slotKindOfCard(a));
                } else if (a.getEstimatedCost() != null) {
                    tickets += a.getEstimatedCost().longValue();
                }
            }
            if (!breakfast) {
                noBreakfast.add(d.getDayNumber() == null ? 1 : d.getDayNumber().intValue());
            }
        }
        var plan = costEstimator.estimate(new com.vietmate.itinerary.service.TripCostEstimator.CostRequest(
                budgetPerPerson, days, nights, party, tickets / party, noBreakfast,
                codes != null && codes.contains(SpecialRequestCatalog.EXTRA_RESERVE), Set.of()));
        for (ItineraryDay d : trip.getDays()) {
            int n = d.getDayNumber() == null ? 1 : d.getDayNumber();
            var dc = plan.days().stream().filter(x -> x.dayNumber() == n).findFirst().orElse(null);
            if (dc == null) {
                continue;
            }
            for (Activity a : d.getActivities()) {
                if (!FinalPlanValidator.isCard(a) || a.isLocked()) {
                    continue;
                }
                boolean priced = a.getEstimatedCost() != null && a.getEstimatedCost().signum() > 0;
                if (priced && !FinalPlanValidator.isGenericCard(a)) {
                    continue; // a chosen place or a price set by the owner stays as it is
                }
                String kind = slotKindOfCard(a);
                Long mid;
                switch (kind == null ? "" : kind) {
                    case "BREAKFAST" -> mid = dc.breakfast() != null ? dc.breakfast() : Long.valueOf(dc.lunch() / 2);
                    case "LUNCH" -> mid = Long.valueOf(dc.lunch());
                    case "LODGING" -> mid = plan.stayPerNight() > 0 ? Long.valueOf(plan.stayPerNight()) : null;
                    default -> mid = Long.valueOf(dc.dinner());
                }
                if (mid == null || mid <= 0) {
                    continue;
                }
                a.setEstimatedCost(BigDecimal.valueOf(plan.groupCost(mid)));
                a.setDetails(limit(com.vietmate.itinerary.service.TripCostEstimator.CostPlan.rangeText(mid), 500));
            }
        }
    }

    /**
     * Meal / overnight cards are MEAL / STAY (generic until a place is chosen);
     * others PLACE or CUSTOM.
     */
    static ActivityType activityTypeOf(String placeId) {
        if (placeId != null && placeId.startsWith("PENDING_MEAL_")) {
            return ActivityType.MEAL;
        }
        if (FixedSlotScheduleHelper.PENDING_LODGING.equals(placeId)) {
            return ActivityType.STAY;
        }
        return StringUtils.hasText(placeId) ? ActivityType.PLACE : ActivityType.CUSTOM;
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

    // ------------------------------------------------------------------ UC041 legs
    // (two destinations / nearby day)

    /**
     * Area of a day: its own destination on a two-destination trip, else the trip
     * destination.
     */
    static String destOf(Trip trip, ItineraryDay day) {
        return day == null ? trip.getDestination() : day.destinationOr(trip.getDestination());
    }

    static String destOf(Trip trip, int dayNumber) {
        for (ItineraryDay d : trip.getDays()) {
            if (d.getDayNumber() != null && d.getDayNumber() == dayNumber) {
                return destOf(trip, d);
            }
        }
        return trip.getDestination();
    }

    /** Morning drive to the next destination of a two-destination trip. */
    record Transfer(String from, String to, LocalTime start, LocalTime end, int minutes) {
    }

    /** Plan of one leg, with the trip's day numbers. */
    record LegPlan(AiItineraryPlan plan, List<CandidatePlace> candidates, boolean realAi) {
    }

    static final LocalTime TRANSFER_START = LocalTime.of(7, 30);

    /**
     * Drive between the centres of two destinations (route service, else the
     * estimate); departs at 07:30.
     */
    Transfer transferBetween(String from, String to) {
        LatLng a = PlacesClient.knownDestinationCenter(from);
        LatLng b = PlacesClient.knownDestinationCenter(to);
        int minutes = 120;
        if (a != null && b != null) {
            Activity x = new Activity();
            x.setLatitude(BigDecimal.valueOf(a.latitude()));
            x.setLongitude(BigDecimal.valueOf(a.longitude()));
            Activity y = new Activity();
            y.setLatitude(BigDecimal.valueOf(b.latitude()));
            y.setLongitude(BigDecimal.valueOf(b.longitude()));
            minutes = computeDisplayedTravelMinutes(x, y);
        }
        // rounded up to 15 minutes, between 30 minutes and 5 hours
        minutes = Math.max(30, Math.min(300, (minutes + 14) / 15 * 15));
        return new Transfer(from, to, TRANSFER_START, TRANSFER_START.plusMinutes(minutes), minutes);
    }

    /**
     * Constraints of a later leg: its first day starts after the transfer (or later
     * if the user asked so).
     */
    static UserPromptConstraints startingFrom(UserPromptConstraints base, int firstDay, int totalDays,
            LocalTime arrival) {
        LocalTime asked = base.earliestStartForDay(firstDay, totalDays, null).orElse(null);
        LocalTime start = asked != null && asked.isAfter(arrival) ? asked : arrival;
        return new UserPromptConstraints(start, false, firstDay, base.latestEnd(), base.applyEndToAllDays(),
                base.endSpecificDay(), base.excludedKeywords(), base.inferredStyle());
    }

    static TripLegs.Leg legOf(List<TripLegs.Leg> legs, int dayNumber) {
        for (TripLegs.Leg l : legs) {
            if (dayNumber >= l.firstDay() && dayNumber <= l.lastDay()) {
                return l;
            }
        }
        return legs.get(legs.size() - 1);
    }

    /** Legs of a saved trip: consecutive days with the same area. */
    static List<TripLegs.Leg> legsOf(Trip trip) {
        List<ItineraryDay> days = new ArrayList<>(trip.getDays());
        days.sort(Comparator.comparingInt(d -> d.getDayNumber() == null ? 1 : d.getDayNumber()));
        int nights = trip.getNightCount() == null ? Math.max(0, days.size() - 1) : trip.getNightCount();
        List<TripLegs.Leg> legs = new ArrayList<>();
        String dest = null;
        int first = 1;
        for (int i = 0; i < days.size(); i++) {
            String d = days.get(i).destinationOr(trip.getDestination());
            if (dest != null && !dest.equals(d)) {
                legs.add(new TripLegs.Leg(dest, first, i, Math.max(0, Math.min(nights, i) - (first - 1))));
                first = i + 1;
            }
            dest = d;
        }
        if (dest != null) {
            legs.add(new TripLegs.Leg(dest, first, days.size(),
                    Math.max(0, Math.min(nights, days.size()) - (first - 1))));
        }
        return legs;
    }

    /**
     * Puts the drive card in front of the first day of a later leg (breakfast moves
     * before it).
     */
    static void addTransferCard(ItineraryDay day, Transfer t) {
        for (Activity a : day.getActivities()) {
            if (a.getStartTime() != null && a.getStartTime().isBefore(t.end())
                    && a.getActivityType() == ActivityType.MEAL) {
                a.setStartTime(t.start().minusMinutes(45));
                a.setEndTime(t.start());
            }
        }
        Activity card = new Activity();
        card.setActivityType(ActivityType.CUSTOM);
        card.setPlaceName(limit(TripLegs.transferCardName(t.from(), t.to()), 200));
        card.setStartTime(t.start());
        card.setEndTime(t.end());
        card.setEstimatedCost(BigDecimal.ZERO);
        int h = t.minutes() / 60;
        int m = t.minutes() % 60;
        card.setReason(limit("Đi từ " + t.from() + " sang " + t.to() + ", khoảng " + (h > 0 ? h + " giờ " : "")
                + (m > 0 ? m + " phút" : "").trim() + " đường bộ. Chi phí đi lại chưa tính trong giá dự kiến.", 500));
        card.setSequence((short) 0);
        // locked: re-planning a day or the whole trip keeps the drive (the owner can
        // unlock it)
        card.setLocked(true);
        day.addActivity(card);
        renumberDaySequences(day);
    }

    /** DEF-96: a long trip needs more places to choose from, or the same sights come back every day. */
    static int candidateCount(int days) {
        return Math.max(PlaceCandidateService.DEFAULT_CANDIDATE_COUNT, days * 6);
    }

    private List<CandidatePlace> retrieveForCreate(String dest, ItineraryForm form, List<String> specialCodes,
            String extraPrompt, int legDays) {
        return specialCodes.isEmpty()
                ? candidateService.retrieveCandidates(
                        dest,
                        (form.getInterests() == null ? "" : form.getInterests()) + " "
                                + (extraPrompt == null ? "" : extraPrompt),
                        Set.of(),
                        candidateCount(legDays),
                        dest.hashCode() ^ legDays)
                : candidateService.retrieveCandidates(
                        dest, legDays, form.getInterests(), specialCodes, extraPrompt, Set.of(),
                        candidateCount(legDays), dest.hashCode() ^ legDays);
    }

    /**
     * Candidates, AI (or the grounded fallback planner) and the fixed meal /
     * overnight slots for one leg.
     * Days are renumbered to the trip's day numbers before the post-processing, so
     * day rules
     * (start times, nights) use the whole trip.
     */
    LegPlan planLeg(TripLegs.Leg leg, String requestText,
            java.util.function.Function<String, List<CandidatePlace>> retriever,
            UserPromptConstraints constraints, List<String> codes, int totalDays, int totalNights,
            long budgetVnd, String pace) {
        return planLeg(leg, requestText, retriever, constraints, codes, totalDays, totalNights,
                budgetVnd, pace, null, AiGenerationProgressListener.NOOP);
    }

    LegPlan planLeg(TripLegs.Leg leg, String requestText,
            java.util.function.Function<String, List<CandidatePlace>> retriever,
            UserPromptConstraints constraints, List<String> codes, int totalDays, int totalNights,
            long budgetVnd, String pace,
            String cacheKey,
            AiGenerationProgressListener progress) {
        String dest = leg.destination();
        List<CandidatePlace> raw = retriever.apply(dest);
        if (raw == null || raw.isEmpty()) {
            throw new AiRuleException("MSG01",
                    "Không tìm thấy địa điểm ứng viên nào cho điểm đến \"" + dest + "\".");
        }
        List<CandidatePlace> candidates = new ArrayList<>(PlanQualityGuard.cleanCandidates(
                withCoordinates(constraints.filterCandidates(raw), dest), dest, leg.days()));
        // v3 sights-only: meals & lodging are always inserted by
        // FixedSlotScheduleHelper, so send only
        // sightseeing stops to the AI model to cut input/output tokens and eliminate
        // wasted meal/hotel generation.
        List<CandidatePlace> sightCandidates = candidates.stream()
                .filter(c -> !c.isRestaurant() && !c.isLodging())
                .toList();
        List<CandidatePlace> aiPromptCandidates = sightCandidates.isEmpty() ? candidates : sightCandidates;
        AiItineraryPlan plan = null;
        boolean realAi = true;
        if (cacheKey != null && planCache != null) {
            var cached = planCache.get(cacheKey);
            if (cached.isPresent()) {
                log.info("AiPlanCache HIT for '{}' ({} days)", dest, leg.days());
                plan = cached.get();
                if (progress != null && plan.days() != null) {
                    progress.onStage(2, 4, "Đã tìm thấy lộ trình chuẩn cho " + dest + " từ bộ nhớ đệm...");
                    int offset = Math.max(0, leg.firstDay() - 1);
                    for (AiItineraryPlan.PlanDay d : plan.days()) {
                        List<Map<String, Object>> actViews = new ArrayList<>();
                        if (d.activities() != null) {
                            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                                Map<String, Object> m = new LinkedHashMap<>();
                                m.put("placeName", a.placeName() != null ? a.placeName() : "");
                                m.put("startTime", a.startTime() != null ? a.startTime() : "");
                                m.put("endTime", a.endTime() != null ? a.endTime() : "");
                                m.put("reason", a.reason() != null ? a.reason() : "");
                                actViews.add(m);
                            }
                        }
                        progress.onDayReady(d.day() + offset, d.theme() != null ? d.theme() : "", actViews);
                    }
                }
            }
        }
        if (plan == null) {
            if (progress != null) {
                progress.onStage(2, 4,
                        "AI đang ghép tuyến & sắp xếp lịch trình " + leg.days() + " ngày tại " + dest + "...");
            }
            try {
                boolean hasListener = progress != null && progress != AiGenerationProgressListener.NOOP;
                plan = hasListener
                        ? aiModelClient.generateItinerary(requestText, dest, leg.days(), budgetVnd, pace,
                                aiPromptCandidates, Math.max(0, leg.firstDay() - 1), progress)
                        : aiModelClient.generateItinerary(requestText, dest, leg.days(), budgetVnd, pace,
                                aiPromptCandidates);
                if (cacheKey != null && planCache != null) {
                    planCache.put(cacheKey, plan);
                }
            } catch (AiServiceException e) {
                realAi = false;
                log.warn("AI model timed out, unavailable, or quota exceeded for '{}' ({} days), "
                        + "falling back to grounded candidate planner: {}", dest, leg.days(), e.getMessage());
                try {
                    plan = AiPromptBuilder.buildGroundedFallbackPlan(
                            requestText, dest, leg.days(), budgetVnd, pace, candidates);
                    mergeFallbackPlanPlacesIntoCandidates(plan, candidates, dest);
                } catch (Exception fallbackEx) {
                    throw new AiRuleException("MSG78",
                            "AI không phản hồi kịp thời hoặc đang quá tải. Vui lòng thử lại hoặc tạo lịch trình trống.");
                }
            }
        }
        plan = renumberDays(plan, leg);
        plan = constraints.enforceOnPlan(plan, totalDays, null, candidates);
        plan = PlanQualityGuard.enforce(plan, candidates, dest, List.of());
        plan = SpecialRequestCatalog.enforceOnPlan(plan, codes, candidates, dest);
        plan = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                plan, dest, totalDays, totalNights, constraints, null, "ALL_TRIP",
                candidates, SpecialRequestCatalog.hasLongNoonRest(codes), codes,
                FeasibilityRules.maxActivitiesPerDay(pace));
        return new LegPlan(plan, candidates, realAi);
    }

    /**
     * At most this many sights are looked up on the map before one plan (each found
     * point is kept in places).
     */
    static final int MAX_GEOCODE_PER_PLAN = 20;

    /**
     * Sights of the place database usually have no coordinates (10 of 167 in Lâm
     * Đồng), so the AI could not
     * group them by area and empty afternoons could not be filled with a place
     * nearby. They are looked up
     * before planning (Geoapify, then cached in places); a sight that is not found
     * stays without coordinates.
     */
    List<CandidatePlace> withCoordinates(List<CandidatePlace> candidates, String dest) {
        if (placesClient == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        LatLng center = PlacesClient.knownDestinationCenter(dest);
        List<CandidatePlace> missing = candidates.stream()
                .filter(c -> !c.isRestaurant() && !c.isLodging() && (c.latitude() == null || c.longitude() == null))
                .limit(MAX_GEOCODE_PER_PLAN)
                .toList();
        if (missing.isEmpty()) {
            return candidates;
        }
        Map<CandidatePlace, LatLng> found = new java.util.concurrent.ConcurrentHashMap<>();
        missing.parallelStream().forEach(c -> {
            LatLng p = lookupCoordinates(c.placeId(), c.name(), c.address(), dest, center);
            if (p != null) {
                found.put(c, p);
            }
        });
        log.info("Map points for '{}': {} of {} sights without coordinates found", dest, found.size(), missing.size());
        List<CandidatePlace> out = new ArrayList<>(candidates.size());
        for (CandidatePlace c : candidates) {
            LatLng p = found.get(c);
            out.add(p == null ? c
                    : new CandidatePlace(c.placeId(), c.name(), c.typeLabel(), c.placeTypeCode(),
                            c.province(), c.address(), c.description(), c.openHours(), p.latitude(), p.longitude(),
                            c.ticketPrice(), c.rating()));
        }
        return out;
    }

    /**
     * Exactly {@code leg.days()} days numbered from {@code leg.firstDay()} (missing
     * days stay empty).
     */
    static AiItineraryPlan renumberDays(AiItineraryPlan plan, TripLegs.Leg leg) {
        List<AiItineraryPlan.PlanDay> out = new ArrayList<>(leg.days());
        for (int i = 0; i < leg.days(); i++) {
            AiItineraryPlan.PlanDay pd = i < plan.days().size() ? plan.days().get(i) : null;
            out.add(new AiItineraryPlan.PlanDay(leg.firstDay() + i,
                    pd == null ? null : pd.theme(), pd == null ? List.of() : pd.activities()));
        }
        return new AiItineraryPlan(plan.title(), plan.summary(), out, plan.totalEstimatedCost(), plan.notes());
    }

    private static String buildGenerationRequestText(
            ItineraryForm form,
            String destination,
            int dayCount,
            int nightCount,
            String extraPrompt,
            String specialNeeds) {

        StringBuilder sb = new StringBuilder();
        sb.append("Đi ").append(destination.trim()).append(" ").append(dayCount).append(" ngày");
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
        sb.append("Đi ").append(destOf(trip, dayNumber)).append(" 1 ngày (Ngày ").append(dayNumber)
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
        List<String> queries = new ArrayList<>(3);
        // many places share a name ("Hương Sơn" exists in several provinces): the
        // district of the address goes
        // into the first query, so "Thắng cảnh Hương Sơn, Huyện Mỹ Đức" is not placed
        // in Thái Bình
        String area = CandidatePlace.areaOf(address);
        if (StringUtils.hasText(placeName) && StringUtils.hasText(area)
                && !placeName.toLowerCase(Locale.ROOT).contains(area.toLowerCase(Locale.ROOT))) {
            queries.add(placeName.trim() + ", " + area.trim());
        }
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
        // snapping meals (never reorder fixed meal/lodging cards or morning hotel departure)
        if (acts.size() >= 3 && acts.stream().noneMatch(Activity::isLocked)) {
            for (int i = 0; i + 2 < acts.size(); i++) {
                if (!isReorderableSight(acts.get(i + 1)) || !isReorderableSight(acts.get(i + 2))) {
                    continue;
                }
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
            // a whole-day place (Tràng An, Bà Nà…) keeps the day it was given; others at
            // most 150 minutes
            int maxVisit = SightTiming.isFullDay(null, cur.getPlaceName()) ? 9 * 60 : 150;
            visitDur[i] = (int) Math.max(30, Math.min(maxVisit, Duration.between(st, et).toMinutes()));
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
            if (origSt >= 16 * 60 && SightTiming.eveningOnly(cur.getPlaceName(), cp != null ? cp.openHours() : null)) {
                naturalFloor[i] = origSt;   // a night market is never pulled forward into the day (DEF-101)
            } else if (isMeal && origSt >= 17 * 60) {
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

        // Refresh estimated coordinates on any pending meal/lodging slot from its
        // neighboring sights
        LatLng dayDestCenter = PlacesClient.knownDestinationCenter(destination);
        for (int i = 0; i < acts.size(); i++) {
            Activity cur = acts.get(i);
            if (FixedSlotScheduleHelper.isPendingChoice(cur.getPlaceId(), cur.getPlaceName())) {
                LatLng prevLoc = null;
                for (int p = i - 1; p >= 0; p--) {
                    if (!FixedSlotScheduleHelper.isPendingChoice(acts.get(p).getPlaceId(),
                            acts.get(p).getPlaceName())) {
                        prevLoc = locOf(acts.get(p));
                        if (prevLoc != null) {
                            break;
                        }
                    }
                }
                LatLng nextLoc = null;
                for (int q = i + 1; q < acts.size(); q++) {
                    if (!FixedSlotScheduleHelper.isPendingChoice(acts.get(q).getPlaceId(),
                            acts.get(q).getPlaceName())) {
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
            String slotKind = cur.getActivityType() == ActivityType.STAY
                    ? "LODGING"
                    : FixedSlotScheduleHelper.slotKindOf(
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
                    int cappedFloor = naturalFloor[i] > exactNext ? Math.min(naturalFloor[i], exactNext + 30)
                            : exactNext;
                    boolean night = naturalFloor[i] > 0 && SightTiming.eveningOnly(cur.getPlaceName(), null);
                    sm = night ? Math.max(naturalFloor[i], exactNext) : cappedFloor;
                }
                dur = visitDur[i];
                // Trim sightseeing end so the next fixed meal/lodging slot (or locked stop)
                // keeps its fixed window
                if (i + 1 < n) {
                    Activity nxt = acts.get(i + 1);
                    String nextKind = FixedSlotScheduleHelper.slotKindOf(
                            nxt.getPlaceId(), nxt.getPlaceName(), nxt.getDetails(), nxt.getReason(),
                            nxt.getStartTime());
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
        String tripDest = trip.getDestination() == null ? "" : trip.getDestination().trim();

        Activity prevNightStay = null;
        int overnightDays = Math.min(totalDays, nights);

        for (int i = 0; i < overnightDays; i++) {
            ItineraryDay currDay = days.get(i);
            int dNum = currDay.getDayNumber() == null ? (i + 1) : currDay.getDayNumber();
            // the night is spent in the area of that day (UC041 two destinations)
            String destination = StringUtils.hasText(currDay.getDestination())
                    ? currDay.getDestination().trim()
                    : tripDest;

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
                boolean userChosenStay = !FixedSlotScheduleHelper.isPendingChoice(lastAct.getPlaceId(), lastAct.getPlaceName());
                if (lastAct.isLocked() || currActs.size() == 1 || userChosenStay) {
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

            // An own activity after the hotel card (a walk at 22:30) does not mean the hotel is missing
            if (stayAct == null) {
                stayAct = currActs.stream()
                        .filter(a -> a.getActivityType() == ActivityType.STAY && a.getStartTime() != null
                                && !a.getStartTime().isBefore(LocalTime.of(18, 0)))
                        .findFirst().orElse(null);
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
                checkIn.setActivityType(ActivityType.STAY);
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
            // AND the user has already selected a concrete hotel/lodging (not
            // PENDING_LODGING)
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
                        && (FeasibilityServiceImpl.isRestActivity(firstNext, null) || isMorningDeparture(firstNext))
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
                alignDayActivitiesForTravelTime(nextDay, destOf(trip, nextDay), List.of(), Map.of(), nextMinStart);
            }
        }

        // Enforce rule: non-overnight final day(s) (dNum > nights) must NOT end at a
        // hotel/lodging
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
            return; // the overnight step adds an honest placeholder later; the model gets no fake
                    // hotel
        }
        candidates.add(stay);
    }

    /**
     * Ensures all places referenced by a {@code train-draft} fallback plan are
     * added to {@code candidates}
     * with full metadata from {@code places_import.json} so they are persisted into
     * {@code places} and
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
                                    null);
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
        String destination = destOf(trip, existingDay) == null ? "" : destOf(trip, existingDay).trim();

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
            // Also ensure unlocked item does not overlap a later locked item (e.g.
            // breakfast before 08:00 locked stop)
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
     * No real hotel was found near the last stop: an honest "choose your own"
     * overnight stop, without a place id
     * and without coordinates (never a point invented next to the last stop, never
     * the city centre). The
     * feasibility check then shows it as a custom place so the Traveler picks a
     * hotel.
     */
    private static CandidatePlace buildFallbackLodgingCandidate(String destination, LatLng anchor, String areaHint) {
        String area = StringUtils.hasText(areaHint) && !PlanQualityGuard.isAdministrativeName(areaHint, "")
                ? areaHint.trim()
                : destination;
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
    /** Legs already asked for: choosing one hotel aligns every day of the trip again (44 s on a 5-day trip). */
    private final Map<String, Integer> displayedMinutes = java.util.Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                    return size() > 3000;
                }
            });

    private int computeDisplayedTravelMinutes(Activity fromAct, Activity toAct) {
        LatLng from = locOf(fromAct);
        LatLng to = locOf(toAct);
        if (from == null || to == null) {
            return 15;
        }
        if (from.equals(to) || from.haversineKm(to) < 0.05) {
            return 5;
        }
        String key = from.latitude() + "," + from.longitude() + "|" + to.latitude() + "," + to.longitude();
        Integer known = displayedMinutes.get(key);
        if (known != null) {
            return known;
        }
        int minutes = askDisplayedTravelMinutes(from, to);
        displayedMinutes.put(key, minutes);
        return minutes;
    }

    private int askDisplayedTravelMinutes(LatLng from, LatLng to) {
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

    // ------------------------------------------------------------------ meal /
    // overnight cards: places nearby

    /**
     * Radius in km: first try, then the wider one when fewer than 3 real places
     * were found.
     */
    static final double MEAL_RADIUS_KM = 2.0, MEAL_RADIUS_WIDE_KM = 5.0;
    static final double STAY_RADIUS_KM = 5.0, STAY_RADIUS_WIDE_KM = 10.0;
    /**
     * Last try when nothing was found in the wide radius (rural / mountain areas).
     */
    static final double RURAL_RADIUS_KM = 20.0;
    static final int MAX_NEARBY_OPTIONS = 5;
    private static final java.time.Duration OFFER_TTL = java.time.Duration.ofMinutes(30);

    /**
     * Places last offered for a card: a choice is accepted only from this list
     * (values never come from the page).
     */
    private record Offer(List<PlaceChoiceOption> options, java.time.Instant at) {
    }

    private final Map<String, Offer> offers = new java.util.concurrent.ConcurrentHashMap<>();

    private static String offerKey(Long tripId, Long activityId) {
        return tripId + ":" + activityId;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlaceChoiceOption> listPlaceOptionsForActivity(Long tripId, Long activityId, Long userId) {
        Trip trip = editableTrip(tripId, userId); // only the person who edits the itinerary chooses (BR-02)
        ItineraryDay targetDay = dayOf(trip, activityId);
        Activity targetAct = activityIn(targetDay, activityId);
        String slotKind = slotKindOfCard(targetAct);
        if (slotKind == null) {
            throw new AiRuleException("Chỉ thẻ bữa ăn hoặc chỗ nghỉ mới có gợi ý quán / chỗ nghỉ gần đây.");
        }
        boolean lodging = "LODGING".equals(slotKind);
        Anchor anchor = anchorOf(trip, targetDay, targetAct);
        if (anchor == null) {
            offers.remove(offerKey(tripId, activityId));
            return List.of(); // the page says "Chưa có vị trí để gợi ý"
        }

        Set<String> used = new HashSet<>();
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (a != targetAct && StringUtils.hasText(a.getPlaceId())
                        && !FixedSlotScheduleHelper.isPendingPlaceId(a.getPlaceId())) {
                    used.add(a.getPlaceId());
                }
            }
        }
        String dest = destOf(trip, targetDay) == null ? "" : destOf(trip, targetDay).trim();
        List<CandidatePlace> found = new ArrayList<>();
        if (candidateService != null) {
            found.addAll(lodging
                    ? candidateService.findNearbyLodgingOptions(dest, anchor.loc(),
                            CandidatePlace.areaOf(anchor.address()), used, 20)
                    : candidateService.findNearbyMealOptions(dest, anchor.loc(), slotKind, used, 20));
        }
        List<CandidatePlace> near = withinRadius(found, anchor.loc(),
                lodging ? STAY_RADIUS_KM : MEAL_RADIUS_KM, lodging ? STAY_RADIUS_WIDE_KM : MEAL_RADIUS_WIDE_KM, dest);

        int party = trip.getPartySize() == null ? 1 : Math.max(1, trip.getPartySize().intValue());
        String costLabel = cardRangeLabel(targetAct, party);
        List<PlaceChoiceOption> options = new ArrayList<>();
        for (CandidatePlace cp : near) {
            LatLng loc = new LatLng(cp.latitude(), cp.longitude());
            double km = Math.round(anchor.loc().haversineKm(loc) * 10.0) / 10.0;
            int minutes = computeTravelMinutesBetween(anchor.loc(), loc);
            String rating = cp.rating() != null ? cp.rating().stripTrailingZeros().toPlainString() + " ★" : null;
            String openHours = StringUtils.hasText(cp.openHours()) ? cp.openHours() : null;
            List<String> highlights = new ArrayList<>();
            highlights.add("Cách " + anchor.name() + " ~" + km + " km (~" + minutes + " phút)");
            if (rating != null) {
                highlights.add("Đánh giá " + rating);
            }
            if (StringUtils.hasText(openHours) && !lodging) {
                highlights.add("Giờ mở cửa: " + openHours);
            }
            String desc = StringUtils.hasText(cp.description()) ? " " + cp.description().trim() : "";
            String reason = (lodging ? "Chỗ nghỉ gần \"" : "Quán gần \"") + anchor.name() + "\", khoảng " + km
                    + " km." + desc;
            String q = cp.latitude() + "," + cp.longitude();
            options.add(new PlaceChoiceOption(
                    cp.placeId(), cp.name(), lodging ? "LODGING" : "MEAL",
                    lodging ? "Khách sạn / chỗ nghỉ" : "Quán ăn / nhà hàng",
                    cp.address(), cp.latitude(), cp.longitude(), rating,
                    lodging ? null : openHours,
                    targetAct.getEstimatedCost() == null ? 0L : targetAct.getEstimatedCost().longValue(),
                    costLabel, km, minutes, highlights, limit(reason, 500),
                    "https://www.openstreetmap.org/?mlat=" + cp.latitude() + "&mlon=" + cp.longitude() + "#map=18/"
                            + q.replace(',', '/')));
        }
        offers.put(offerKey(tripId, activityId), new Offer(List.copyOf(options), java.time.Instant.now()));
        return options;
    }

    private static BigDecimal parseLeadingRating(String ratingText) {
        if (!StringUtils.hasText(ratingText)) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(ratingText);
        if (!m.find()) {
            return null;
        }
        try {
            BigDecimal val = new BigDecimal(m.group(1));
            if (val.compareTo(BigDecimal.ZERO) > 0 && val.compareTo(new BigDecimal("5.0")) <= 0) {
                return val.setScale(1, RoundingMode.HALF_UP);
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }

    /** Real places with coordinates inside the radius (widened when fewer than 3), nearest first, at most 5. */
    static List<CandidatePlace> withinRadius(List<CandidatePlace> found, LatLng anchor, double radiusKm, double wideKm) {
        return withinRadius(found, anchor, radiusKm, wideKm, "");
    }

    static List<CandidatePlace> withinRadius(
            List<CandidatePlace> found, LatLng anchor, double radiusKm, double wideKm, String destination) {
        List<CandidatePlace> withLoc = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (CandidatePlace cp : found) {
            if (cp == null || cp.latitude() == null || cp.longitude() == null || !StringUtils.hasText(cp.name())
                    || PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                    || PlanQualityGuard.isGenericStay(cp.name())
                    || !seen.add(PlanQualityGuard.compactNameKey(cp.name()))) {
                continue;
            }
            withLoc.add(cp);
        }
        withLoc.sort(Comparator.comparingDouble(cp -> anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude()))));
        List<CandidatePlace> out = new ArrayList<>();
        for (CandidatePlace cp : withLoc) {
            if (anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) <= radiusKm) {
                out.add(cp);
            }
        }
        if (out.size() < 3) {
            out.clear();
            for (CandidatePlace cp : withLoc) {
                if (anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) <= wideKm) {
                    out.add(cp);
                }
            }
        }
        if (out.isEmpty()) {
            // Mountain / rural area (Hà Giang…): the nearest town may be further; the card
            // shows the distance
            for (CandidatePlace cp : withLoc) {
                if (anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) <= RURAL_RADIUS_KM) {
                    out.add(cp);
                }
            }
        }
        return out.size() <= MAX_NEARBY_OPTIONS ? out : new ArrayList<>(out.subList(0, MAX_NEARBY_OPTIONS));
    }

    /** The place a meal / overnight card is searched around. */
    private record Anchor(LatLng loc, String name, String address) {
    }

    /**
     * The last earlier activity of the day with real coordinates (a generic card
     * does not count). For the
     * first card of a day (breakfast) it is the lodging chosen for the night
     * before, otherwise the first
     * sight of the day. Null when no such place exists.
     */
    private Anchor anchorOf(Trip trip, ItineraryDay day, Activity target) {
        List<Activity> acts = sortedActivities(day);
        int idx = acts.indexOf(target);
        for (int i = idx - 1; i >= 0; i--) {
            Activity a = acts.get(i);
            if (hasRealLocation(a)) {
                return new Anchor(locOf(a), a.getPlaceName(), a.getAddress());
            }
        }
        int dNum = day.getDayNumber() == null ? 1 : day.getDayNumber();
        for (ItineraryDay d : trip.getDays()) {
            if (d.getDayNumber() != null && d.getDayNumber() == dNum - 1) {
                List<Activity> prev = sortedActivities(d);
                for (int i = prev.size() - 1; i >= 0; i--) {
                    Activity a = prev.get(i);
                    if (a.getActivityType() == ActivityType.STAY && hasRealLocation(a)) {
                        return new Anchor(locOf(a), a.getPlaceName(), a.getAddress());
                    }
                }
            }
        }
        for (int i = idx + 1; i < acts.size(); i++) {
            Activity a = acts.get(i);
            if (hasRealLocation(a) && a.getActivityType() != ActivityType.MEAL
                    && a.getActivityType() != ActivityType.STAY) {
                return new Anchor(locOf(a), a.getPlaceName(), a.getAddress());
            }
        }
        return null;
    }

    /**
     * Coordinates of a real place: a generic meal / overnight card only has an
     * estimated area point.
     */
    private static boolean hasRealLocation(Activity a) {
        return a.getLatitude() != null && a.getLongitude() != null
                && !FixedSlotScheduleHelper.isPendingChoice(a.getPlaceId(), a.getPlaceName());
    }

    private static List<Activity> sortedActivities(ItineraryDay day) {
        List<Activity> acts = new ArrayList<>(day.getActivities());
        acts.sort(Comparator
                .comparing((Activity a) -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence())
                .thenComparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));
        return acts;
    }

    private static ItineraryDay dayOf(Trip trip, Long activityId) {
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (activityId.equals(a.getId())) {
                    return d;
                }
            }
        }
        throw new java.util.NoSuchElementException("Activity not found: " + activityId);
    }

    private static Activity activityIn(ItineraryDay day, Long activityId) {
        return day.getActivities().stream().filter(a -> activityId.equals(a.getId())).findFirst()
                .orElseThrow(() -> new java.util.NoSuchElementException("Activity not found: " + activityId));
    }

    /**
     * BREAKFAST / LUNCH / DINNER / LATE / LODGING of a meal or overnight card, null
     * for other activities.
     */
    static String slotKindOfCard(Activity a) {
        String kind = FixedSlotScheduleHelper.slotKindOf(a.getPlaceId(), a.getPlaceName(), a.getDetails(),
                a.getReason(), a.getStartTime());
        if (a.getActivityType() == ActivityType.STAY) {
            return "LODGING";
        }
        if (a.getActivityType() == ActivityType.MEAL) {
            return kind == null || "LODGING".equals(kind) ? "DINNER" : kind;
        }
        return FixedSlotScheduleHelper.isPendingPlaceId(a.getPlaceId()) ? kind : null;
    }

    /**
     * "120.000 – 180.000 đ / người" of a card, from its estimated cost (group) and
     * the party size.
     */
    private static String cardRangeLabel(Activity a, int party) {
        if (a.getEstimatedCost() == null || a.getEstimatedCost().signum() <= 0) {
            return null;
        }
        return com.vietmate.itinerary.dto.CostRange.label(a.getEstimatedCost().longValue() / Math.max(1, party));
    }

    @Override
    @Transactional
    public String reportClosedPlace(Long tripId, Long activityId, Long userId, String placeId) {
        Trip trip = editableTrip(tripId, userId); // only the person who chooses the places reports them (BR-02)
        ItineraryDay targetDay = dayOf(trip, activityId);
        Activity targetAct = activityIn(targetDay, activityId);
        String slotKind = slotKindOfCard(targetAct);
        Offer offer = offers.get(offerKey(tripId, activityId));
        PlaceChoiceOption reported = slotKind == null || offer == null || !StringUtils.hasText(placeId) ? null
                : offer.options().stream().filter(o -> placeId.equals(o.placeId())).findFirst().orElse(null);
        if (reported == null) {
            throw new AiRuleException("Danh sách gợi ý đã cũ. Hãy mở lại \"Gợi ý gần đây\" rồi báo lại.");
        }
        if (candidateService != null) {
            candidateService.markPlaceClosed(reported.placeId(), reported.name(), reported.address(),
                    destOf(trip, targetDay), "LODGING".equals(slotKind) ? "HOTEL" : "RESTAURANT",
                    reported.latitude(), reported.longitude());
        }
        List<PlaceChoiceOption> left = offer.options().stream().filter(o -> o != reported).toList();
        offers.put(offerKey(tripId, activityId), new Offer(left, offer.at()));
        return reported.name();
    }

    @Override
    @Transactional
    public void choosePlaceForActivity(Long tripId, Long activityId, Long userId, PlaceChoiceOption chosen) {
        if (chosen == null || !StringUtils.hasText(chosen.name())) {
            throw new AiRuleException("Vui lòng chọn một địa điểm hợp lệ.");
        }
        Trip trip = editableTrip(tripId, userId);
        ItineraryDay targetDay = dayOf(trip, activityId);
        Activity targetAct = activityIn(targetDay, activityId);
        String slotKind = slotKindOfCard(targetAct);
        if (slotKind == null) {
            throw new AiRuleException("Chỉ thẻ bữa ăn hoặc chỗ nghỉ mới chọn quán / chỗ nghỉ được.");
        }
        boolean isLodging = "LODGING".equals(slotKind);

        PlaceChoiceOption picked;
        if (StringUtils.hasText(chosen.placeId())) {
            Offer offer = offers.get(offerKey(tripId, activityId));
            picked = offer == null || offer.at().plus(OFFER_TTL).isBefore(java.time.Instant.now()) ? null
                    : offer.options().stream().filter(o -> chosen.placeId().equals(o.placeId())).findFirst()
                            .orElse(null);
            if (picked == null) {
                throw new AiRuleException("Danh sách gợi ý đã cũ. Hãy mở lại \"Gợi ý gần đây\" rồi chọn.");
            }
            ensureCandidatePlacesInDb(List.of(new CandidatePlace(
                    picked.placeId(), picked.name(),
                    isLodging ? "khách sạn, nhà nghỉ" : "nhà hàng, quán ăn",
                    isLodging ? "HOTEL" : "RESTAURANT",
                    destOf(trip, targetDay), picked.address(), null, picked.openHours(),
                    picked.latitude(), picked.longitude(), null, parseLeadingRating(picked.ratingLabel()))));
            targetAct.setPlaceId(picked.placeId());
            if (picked.latitude() != null && picked.longitude() != null) {
                targetAct.setLatitude(BigDecimal.valueOf(picked.latitude()).setScale(7, RoundingMode.HALF_UP));
                targetAct.setLongitude(BigDecimal.valueOf(picked.longitude()).setScale(7, RoundingMode.HALF_UP));
            }
            targetAct.setReason(limit(picked.recommendationReason(), 500));
        } else {
            // "Nhập thủ công": the owner types the name and may pin the point on the small map of the card;
            // without a point routes and the map skip the stop
            picked = chosen;
            boolean pinned = chosen.latitude() != null && chosen.longitude() != null;
            if (pinned && !(Math.abs(chosen.latitude()) <= 90 && Math.abs(chosen.longitude()) <= 180)) {
                throw new AiRuleException("Vị trí ghim trên bản đồ không hợp lệ. Hãy ghim lại.");
            }
            targetAct.setPlaceId(null);
            targetAct.setLatitude(pinned ? BigDecimal.valueOf(chosen.latitude()).setScale(7, RoundingMode.HALF_UP) : null);
            targetAct.setLongitude(pinned ? BigDecimal.valueOf(chosen.longitude()).setScale(7, RoundingMode.HALF_UP) : null);
            targetAct.setReason(null);   // the old text talks about the place that was there before
        }
        // The card stays a meal / overnight card with its estimated price range (giá dự
        // kiến)
        targetAct.setActivityType(isLodging ? ActivityType.STAY : ActivityType.MEAL);
        // "Ăn trưa – Quán …"; an overnight card keeps the hotel name (the next day
        // starts "from" it)
        targetAct.setPlaceName(
                limit(isLodging ? picked.name().trim() : cardPrefix(slotKind) + " – " + picked.name().trim(), 200));
        targetAct.setAddress(limit(picked.address(), 300));

        String dest = destOf(trip, targetDay) == null ? "" : destOf(trip, targetDay).trim();
        alignDayActivitiesForTravelTime(targetDay, dest, List.of(), Map.of(), null);
        if (isLodging) {
            // A group books one hotel for the whole stay and comes back to it every night,
            // even after a far day trip: the other nights in the same area get it too
            for (ItineraryDay other : otherLodgingDays(trip, targetDay)) {
                for (Activity card : unlockedLodgingCards(other)) {
                    copyLodging(targetAct, card);
                }
                String otherDest = destOf(trip, other) == null ? "" : destOf(trip, other).trim();
                alignDayActivitiesForTravelTime(other, otherDest, List.of(), Map.of(), null);
            }
            applyOvernightLodgingContinuity(trip, UserPromptConstraints.NONE);
            trip.getDays().forEach(this::closeTravelGaps);
        } else {
            closeTravelGaps(targetDay);
        }
        tripRepository.save(trip);
        offers.remove(offerKey(tripId, activityId));
        if (feasibilityService != null) {
            feasibilityService.check(tripId, userId, FeasibilityTriggerType.MANUAL_EDIT);
        }
    }

    @Override
    @Transactional
    public void clearPlaceForActivity(Long tripId, Long activityId, Long userId) {
        Trip trip = editableTrip(tripId, userId);
        ItineraryDay targetDay = dayOf(trip, activityId);
        Activity targetAct = activityIn(targetDay, activityId);
        String slotKind = slotKindOfCard(targetAct);
        if (slotKind == null) {
            throw new AiRuleException("Chỉ thẻ bữa ăn hoặc chỗ nghỉ mới bỏ chọn được.");
        }
        boolean isLodging = "LODGING".equals(slotKind);
        String clearedId = targetAct.getPlaceId();
        String clearedName = targetAct.getPlaceName();
        resetCard(trip, targetDay, targetAct, slotKind);
        if (isLodging && !FixedSlotScheduleHelper.isPendingChoice(clearedId, clearedName)) {
            // the hotel was set for the whole stay, so it is cleared on every night that has it
            for (ItineraryDay other : otherLodgingDays(trip, targetDay)) {
                for (Activity card : unlockedLodgingCards(other)) {
                    if (sameLodging(card, clearedId, clearedName)) {
                        resetCard(trip, other, card, slotKind);
                    }
                }
            }
        }
        if (isLodging) {
            applyOvernightLodgingContinuity(trip, UserPromptConstraints.NONE);
        }
        tripRepository.save(trip);
        if (feasibilityService != null) {
            feasibilityService.check(tripId, userId, FeasibilityTriggerType.MANUAL_EDIT);
        }
    }

    /** The card back to its generic "not chosen yet" form with its estimated price range. */
    private static void resetCard(Trip trip, ItineraryDay day, Activity card, String slotKind) {
        boolean isLodging = "LODGING".equals(slotKind);
        card.setPlaceId(pendingIdOf(slotKind));
        card.setActivityType(isLodging ? ActivityType.STAY : ActivityType.MEAL);
        card.setPlaceName(isLodging ? "Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)"
                : cardPrefix(slotKind) + " (Chưa chọn quán)");
        card.setAddress("Khu vực " + (destOf(trip, day) == null ? "" : destOf(trip, day).trim())
                + " (vị trí ước tính trước khi chọn)");
        card.setLatitude(null);
        card.setLongitude(null);
    }

    /**
     * The other days of the trip that are spent in the same area as {@code day}. A
     * trip with two destinations (UC041) sleeps in the area of each day, so a hotel
     * chosen in one area is not copied to the nights of the other one.
     */
    private static List<ItineraryDay> otherLodgingDays(Trip trip, ItineraryDay day) {
        String area = destOf(trip, day) == null ? "" : destOf(trip, day).trim();
        List<ItineraryDay> out = new ArrayList<>();
        for (ItineraryDay d : trip.getDays()) {
            String other = destOf(trip, d) == null ? "" : destOf(trip, d).trim();
            if (d != day && area.equalsIgnoreCase(other)) {
                out.add(d);
            }
        }
        return out;
    }

    /** Overnight cards of a day the owner has not locked (a locked card keeps its own hotel). */
    private static List<Activity> unlockedLodgingCards(ItineraryDay day) {
        return day.getActivities().stream()
                .filter(a -> !a.isLocked() && "LODGING".equals(slotKindOfCard(a)))
                .toList();
    }

    private static boolean sameLodging(Activity card, String placeId, String placeName) {
        if (StringUtils.hasText(placeId)) {
            return placeId.equals(card.getPlaceId());
        }
        return StringUtils.hasText(placeName) && placeName.equalsIgnoreCase(card.getPlaceName());
    }

    /** Puts the hotel chosen on one night on another overnight card; times and price stay. */
    private static void copyLodging(Activity from, Activity to) {
        to.setPlaceId(from.getPlaceId());
        to.setActivityType(ActivityType.STAY);
        to.setPlaceName(from.getPlaceName());
        to.setAddress(from.getAddress());
        to.setLatitude(from.getLatitude());
        to.setLongitude(from.getLongitude());
        to.setReason(from.getReason());
    }

    private static boolean isMorningDeparture(Activity a) {
        if (a == null) {
            return false;
        }
        String r = a.getReason();
        if (r != null && (r.startsWith("Trả phòng / Khởi hành") || r.contains("khởi hành ngày mới"))) {
            return true;
        }
        String n = a.getPlaceName();
        return n != null && n.startsWith("Khởi hành từ ");
    }

    private static boolean isReorderableSight(Activity a) {
        return a != null
                && !a.isLocked()
                && a.getActivityType() == ActivityType.PLACE
                && !FixedSlotScheduleHelper.isPendingChoice(a.getPlaceId(), a.getPlaceName())
                && !FeasibilityServiceImpl.isMealActivity(a, null)
                && !FeasibilityServiceImpl.isRestActivity(a, null)
                && !isMorningDeparture(a);
    }

    private static String pendingIdOf(String slotKind) {
        return switch (slotKind) {
            case "BREAKFAST" -> FixedSlotScheduleHelper.PENDING_MEAL_BREAKFAST;
            case "LUNCH" -> FixedSlotScheduleHelper.PENDING_MEAL_LUNCH;
            case "LODGING" -> FixedSlotScheduleHelper.PENDING_LODGING;
            default -> FixedSlotScheduleHelper.PENDING_MEAL_DINNER;
        };
    }

    private static String cardPrefix(String slotKind) {
        return switch (slotKind) {
            case "BREAKFAST" -> "Ăn sáng";
            case "LUNCH" -> "Ăn trưa";
            case "LODGING" -> "Nghỉ đêm";
            default -> "Ăn tối";
        };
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
