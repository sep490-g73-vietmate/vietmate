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
import com.vietmate.ai.service.PlaceCandidateService;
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
import com.vietmate.place.client.RoutesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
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
 * Implementation of UC041 (Generate Itinerary with AI), UC042 (Regenerate Part with AI),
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
        String specialNeeds = loadUserSpecialNeeds(userId);
        String requestText = buildGenerationRequestText(form, dayCount, extraPrompt, specialNeeds);
        long budgetVnd = (form.getBudget() != null && form.getBudget().signum() > 0)
                ? form.getBudget().longValue()
                : dayCount * 1_500_000L * Math.max(1, form.getPartySize() == null ? 1 : form.getPartySize());
        String pace = AiModelClient.normalizePace(
                form.getTravelStyle() != null ? form.getTravelStyle().name() : null);

        List<CandidatePlace> candidates = candidateService.retrieveCandidates(
                destination,
                (form.getInterests() == null ? "" : form.getInterests()) + " " + (extraPrompt == null ? "" : extraPrompt),
                Set.of(),
                PlaceCandidateService.DEFAULT_CANDIDATE_COUNT,
                destination.hashCode() ^ dayCount);

        if (candidates.isEmpty()) {
            throw new AiRuleException("MSG01", "Không tìm thấy địa điểm ứng viên nào cho điểm đến \"" + destination + "\".");
        }

        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(requestText, destination, dayCount, budgetVnd, pace, candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn("AI model timed out, unavailable, or quota exceeded for '{}' ({} days), falling back to grounded candidate planner: {}",
                    destination, dayCount, e.getMessage());
            try {
                plan = AiPromptBuilder.buildGroundedFallbackPlan(
                        requestText, destination, dayCount, budgetVnd, pace, candidates);
            } catch (Exception fallbackEx) {
                throw new AiRuleException("MSG78",
                        "AI không phản hồi kịp thời hoặc đang quá tải. Vui lòng thử lại hoặc tạo lịch trình trống.");
            }
        }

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
            ensureActivityCoordinates(day, destination);
            alignDayActivitiesForTravelTime(day, destination, candidates, candidateById);
            trip.addDay(day);
        }
        applyOvernightLodgingContinuity(trip);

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

        // UC042 Alt Step 4: If all activities in the selected part are locked, display MSG85 and do not call AI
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
            boolean isTargetDay = d.getId().equals(targetDay.getId());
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
        String pace = AiModelClient.normalizePace(
                trip.getTravelStyle() != null ? trip.getTravelStyle().name() : null);

        String query = (trip.getInterests() == null ? "" : trip.getInterests())
                + (StringUtils.hasText(form.getNote()) ? " " + form.getNote() : "");
        int regenCandidateLimit = scope == RegenerateScope.ALL_DAY ? 12 : 10;
        List<CandidatePlace> candidates = candidateService.retrieveCandidates(
                trip.getDestination(),
                query,
                excludePlaceIds,
                regenCandidateLimit,
                System.nanoTime());

        if (candidates.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }

        String regenRequest = buildRegenerateRequest(trip, dayNumber, scope, form.getNote(), lockedDescriptions);
        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(regenRequest, trip.getDestination(), 1, remainingBudget, pace, candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn("AI model regenerate timed out or unavailable for trip {} day {} {}, using grounded candidate planner: {}",
                    tripId, dayNumber, scope, e.getMessage());
            try {
                plan = AiPromptBuilder.buildGroundedFallbackPlan(
                        regenRequest, trip.getDestination(), 1, remainingBudget, pace, candidates);
            } catch (Exception fallbackEx) {
                throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
            }
        }

        if (aiCoinService != null && usedRealAi) {
            aiCoinService.spend(userId, coinCost, AiCoinTxType.AI_REGENERATE, tripId,
                    "REGEN:" + tripId + ":" + dayNumber + ":" + scope.name() + ":" + System.nanoTime(),
                    "Làm lại Ngày " + dayNumber + " (" + scope.label() + ") bằng AI");
        }

        List<AiItineraryPlan.PlanActivity> rawProposed = plan.days().isEmpty()
                ? List.of()
                : plan.days().get(0).activities();

        // Filter to scope and avoid overlapping locked activities in the same day
        List<Activity> lockedInDay = dayActs.stream().filter(Activity::isLocked).toList();
        List<AiItineraryPlan.PlanActivity> filteredProposed = new ArrayList<>();
        for (AiItineraryPlan.PlanActivity pa : rawProposed) {
            LocalTime st = parseTimeSafe(pa.startTime());
            LocalTime et = parseTimeSafe(pa.endTime());
            if (scope != RegenerateScope.ALL_DAY && st != null && !scope.includes(st)) {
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

        List<RegeneratePreview.ExistingItem> existingItems = actsInScope.stream()
                .map(a -> new RegeneratePreview.ExistingItem(
                        a.getId(),
                        a.getSequence() == null ? 1 : a.getSequence().intValue(),
                        a.getPlaceName(),
                        a.getAddress(),
                        a.getStartTime(),
                        a.getEndTime(),
                        a.getEstimatedCost(),
                        a.isLocked()
                ))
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
        String pace = AiModelClient.normalizePace(
                trip.getTravelStyle() != null ? trip.getTravelStyle().name() : null);

        String query = (trip.getInterests() == null ? "" : trip.getInterests())
                + (StringUtils.hasText(note) ? " " + note : "");
        List<CandidatePlace> candidates = candidateService.retrieveCandidates(
                trip.getDestination(), query, lockedPlaceIds,
                PlaceCandidateService.DEFAULT_CANDIDATE_COUNT, System.nanoTime());
        if (candidates.isEmpty()) {
            throw new AiRuleException("MSG78", MSG78_REGENERATE_FAILED);
        }

        StringBuilder req = new StringBuilder("Tạo lại toàn bộ lịch trình ")
                .append(numDays).append(" ngày tại ").append(trip.getDestination());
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

        AiItineraryPlan plan;
        boolean usedRealAi = true;
        try {
            plan = aiModelClient.generateItinerary(req.toString(), trip.getDestination(), numDays, remainingBudget, pace, candidates);
        } catch (AiServiceException e) {
            usedRealAi = false;
            log.warn("AI full-trip regenerate timed out or unavailable for trip {}, using grounded candidate planner: {}",
                    trip.getId(), e.getMessage());
            plan = AiPromptBuilder.buildGroundedFallbackPlan(
                    req.toString(), trip.getDestination(), numDays, remainingBudget, pace, candidates);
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
                proposedDays = MAPPER.readValue(proposalJson, new TypeReference<List<AiItineraryPlan.PlanDay>>() { });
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
            proposed = MAPPER.readValue(proposalJson, new TypeReference<List<AiItineraryPlan.PlanActivity>>() { });
        } catch (Exception e) {
            throw new AiRuleException("Dữ liệu phương án AI không hợp lệ. Vui lòng tạo lại.");
        }
        if (proposed == null || proposed.isEmpty()) {
            throw new AiRuleException("Không có hoạt động mới nào để áp dụng.");
        }

        // Remove only UNLOCKED activities inside the chosen scope; keep locked activities and out-of-scope activities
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

        tripRepository.save(trip);
        ensureActivityCoordinates(targetDay, trip.getDestination());
        alignDayActivitiesForTravelTime(targetDay, trip.getDestination(), List.of(), Map.of());
        applyOvernightLodgingContinuity(trip);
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
                        FixSuggestion timeFix = buildTimeAdjustmentSuggestion(act, dayNum, issue);
                        if (timeFix != null) {
                            suggestions.add(timeFix);
                        }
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
            // UC044 Step 6: Replace place on ACTIVITY, keeping start_time and end_time unchanged
            act.setPlaceId(chosen.suggestedPlaceId());
            act.setActivityType(StringUtils.hasText(chosen.suggestedPlaceId()) ? ActivityType.PLACE : ActivityType.CUSTOM);
            act.setPlaceName(chosen.suggestedPlaceName());
            if (StringUtils.hasText(chosen.suggestedAddress())) {
                act.setAddress(chosen.suggestedAddress());
            }
            LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(trip.getDestination());
            Double lat = chosen.latitude();
            Double lng = chosen.longitude();
            if (lat != null && lng != null && destCenter != null && destCenter.haversineKm(new LatLng(lat, lng)) > 70.0) {
                lat = null;
                lng = null;
            }
            if (lat == null || lng == null) {
                LatLng fallback = com.vietmate.place.client.PlacesClient.fallbackCoordinateInDestination(trip.getDestination(), act.getPlaceName());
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

            // Ensure start time has sufficient gap from previous stop to avoid TRAVEL_TIME / OVERLAP errors
            LatLng prevLoc = findPreviousStopLocation(act.getDay(), act);
            List<Activity> dayActs = new ArrayList<>(act.getDay().getActivities());
            dayActs.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
            int idx = dayActs.indexOf(act);
            if (idx > 0 && lat != null && lng != null) {
                Activity prevAct = dayActs.get(idx - 1);
                if (prevAct.getEndTime() != null && act.getStartTime() != null) {
                    double distKm = prevLoc != null ? prevLoc.haversineKm(new LatLng(lat, lng)) : 2.0;
                    int travelMins = Math.max(5, (int) Math.ceil((distKm / 30.0) * 60.0));
                    int minGap = travelMins + 10;
                    if (act.getStartTime().isBefore(prevAct.getEndTime().plusMinutes(minGap))) {
                        long duration = Math.max(30, Duration.between(act.getStartTime(), act.getEndTime()).toMinutes());
                        LocalTime newStart = prevAct.getEndTime().plusMinutes(minGap);
                        if (!newStart.isAfter(LocalTime.of(22, 0))) {
                            Duration shift = Duration.between(act.getStartTime(), newStart);
                            act.setStartTime(newStart);
                            LocalTime newEnd = newStart.plusMinutes(duration);
                            act.setEndTime(newEnd.isBefore(newStart) ? LocalTime.of(23, 0) : newEnd);
                            shiftSubsequentUnlockedActivities(act.getDay(), act, shift);
                        }
                    }
                }
            }
        } else if (chosen.isAdjustTime()) {
            LocalTime newStart = parseTimeSafe(chosen.suggestedStartTime());
            LocalTime newEnd = parseTimeSafe(chosen.suggestedEndTime());
            if (newStart != null && newEnd != null && newEnd.isAfter(newStart)) {
                Duration shift = act.getStartTime() != null
                        ? Duration.between(act.getStartTime(), newStart)
                        : Duration.ZERO;
                act.setStartTime(newStart);
                act.setEndTime(newEnd);
                // Shift subsequent unlocked activities in the same day if they now overlap (GBR-20)
                shiftSubsequentUnlockedActivities(act.getDay(), act, shift);
            }
        } else if ("ADJUST_COST".equalsIgnoreCase(chosen.actionType()) && chosen.suggestedCost() != null) {
            act.setEstimatedCost(chosen.suggestedCost());
        }

        activityRepository.saveAll(act.getDay().getActivities());
        activityRepository.flush();

        // Remove applied suggestion AND any other suggestions for this replaced activity, then re-check
        List<FixSuggestion> remaining = current.stream()
                .filter(s -> !suggestionId.equals(s.id())
                        && (chosen.activityId() == null || !chosen.activityId().equals(s.activityId())))
                .toList();
        FeasibilityReportView updatedReport = feasibilityService.check(tripId, userId, FeasibilityTriggerType.APPLY_FIX);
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
                        ? cp.ticketPrice().multiply(BigDecimal.valueOf(Math.max(1, trip.getPartySize() == null ? 1 : trip.getPartySize())))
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
                reason
        );
    }

    private static FixSuggestion buildTimeAdjustmentSuggestion(Activity act, int dayNum, FeasibilityIssue issue) {
        List<Activity> list = new ArrayList<>(act.getDay().getActivities());
        list.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        int idx = list.indexOf(act);
        if (idx <= 0 || act.getStartTime() == null || act.getEndTime() == null) {
            return null;
        }
        Activity prev = list.get(idx - 1);
        if (prev.getEndTime() == null) {
            return null;
        }
        long durationMins = Math.max(30, Duration.between(act.getStartTime(), act.getEndTime()).toMinutes());
        int neededGap = 30;
        if (issue != null && StringUtils.hasText(issue.message())) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*phút").matcher(issue.message());
            int foundMins = 0;
            while (m.find()) {
                try {
                    foundMins = Math.max(foundMins, Integer.parseInt(m.group(1)));
                } catch (Exception ignored) {}
            }
            if (foundMins > 0 && foundMins < 90) {
                neededGap = Math.min(90, foundMins + 15);
            }
        }
        LocalTime newStart = prev.getEndTime().plusMinutes(neededGap);
        if (newStart.isAfter(LocalTime.of(22, 0))) {
            return null;
        }
        LocalTime newEnd = newStart.plusMinutes(durationMins);
        if (newEnd.isBefore(newStart)) {
            newEnd = LocalTime.of(23, 0);
        }
        return new FixSuggestion(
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
                "Lùi giờ bắt đầu sang " + newStart + " – " + newEnd + " (dành 30 phút di chuyển sau \""
                        + prev.getPlaceName() + "\")."
        );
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
                        + "\" xuống phương án tiết kiệm hơn để cân đối ngân sách."
        );
    }

    private static void shiftSubsequentUnlockedActivities(ItineraryDay day, Activity changed, Duration shift) {
        if (shift.isZero() || shift.isNegative()) {
            return;
        }
        List<Activity> acts = new ArrayList<>(day.getActivities());
        acts.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        int idx = acts.indexOf(changed);
        if (idx < 0) {
            return;
        }
        LocalTime prevEnd = changed.getEndTime();
        for (int i = idx + 1; i < acts.size(); i++) {
            Activity next = acts.get(i);
            if (next.isLocked() || next.getStartTime() == null || next.getEndTime() == null || prevEnd == null) {
                break;
            }
            if (next.getStartTime().isBefore(prevEnd.plusMinutes(15))) {
                long dur = Math.max(30, Duration.between(next.getStartTime(), next.getEndTime()).toMinutes());
                LocalTime ns = prevEnd.plusMinutes(20);
                if (!ns.isAfter(LocalTime.of(22, 0))) {
                    next.setStartTime(ns);
                    LocalTime ne = ns.plusMinutes(dur);
                    next.setEndTime(ne.isBefore(ns) ? LocalTime.of(23, 0) : ne);
                }
            }
            prevEnd = next.getEndTime();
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

    private void ensureCandidatePlacesInDb(List<CandidatePlace> candidates) {
        for (CandidatePlace cp : candidates) {
            if (!StringUtils.hasText(cp.placeId())) {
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
                    placeRepository.save(p);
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
            String extraPrompt,
            String specialNeeds) {

        StringBuilder sb = new StringBuilder();
        sb.append("Đi ").append(form.getDestination().trim()).append(" ").append(dayCount).append(" ngày");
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
            List<String> lockedDescriptions) {

        StringBuilder sb = new StringBuilder();
        sb.append("Đi ").append(trip.getDestination()).append(" 1 ngày (Ngày ").append(dayNumber)
                .append(", phạm vi: ").append(scope.label()).append(")");
        if (StringUtils.hasText(trip.getInterests())) {
            sb.append(", thích ").append(trip.getInterests().toLowerCase(Locale.ROOT));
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
            return MAPPER.readValue(json, new TypeReference<List<FixSuggestion>>() { });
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
     * Resolves missing coordinates on AI-generated activities using DB cache or Geoapify Places API (by name, then
     * falling back to address) so both the itinerary page and the route detail page show identical stops and pins.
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
            LatLng resolved = lookupCoordinates(a.getPlaceId(), a.getPlaceName(), a.getAddress(), destination, destCenter);
            if (resolved != null) {
                a.setLatitude(BigDecimal.valueOf(resolved.latitude()).setScale(7, RoundingMode.HALF_UP));
                a.setLongitude(BigDecimal.valueOf(resolved.longitude()).setScale(7, RoundingMode.HALF_UP));
            }
        }
    }

    private LatLng lookupCoordinates(
            String placeId, String placeName, String address, String destination, LatLng destCenter) {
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
            } catch (Exception ignored) { }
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
            } catch (Exception ignored) { }
        }
        return null;
    }

    /**
     * Aligns stop ordering (snapping far restaurants — especially the end-of-day dinner — to nearby restaurants within
     * <= 10 km or the same district) and shifts unlocked activity start/end times so every consecutive leg satisfies
     * real Geoapify driving duration, eliminating long detours for meals and TRAVEL_TIME errors.
     */
    private void alignDayActivitiesForTravelTime(
            ItineraryDay day,
            String destination,
            List<CandidatePlace> allCandidates,
            Map<String, CandidatePlace> candidateById) {

        List<Activity> acts = new ArrayList<>(day.getActivities());
        if (acts.size() < 2) {
            return;
        }
        acts.sort(Comparator
                .comparing((Activity a) -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence())
                .thenComparing(a -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));

        // 1. Eliminate geographic ping-pong FIRST so sights stay grouped before snapping meals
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

        // 2. Snap any unlocked meal stop > 10 km (or different district) from its preceding stop to a nearby restaurant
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
            if (cur.isLocked()) {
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

            // 2b. If still > 12 km from preceding stop and anchorLoc is known, query nearby restaurants within 5-10 km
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
                } catch (Exception ignored) { }
            }

            if (bestFood != null) {
                ensureCandidatePlacesInDb(List.of(bestFood));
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

        // 3. Query exact travel minutes per leg (same RoutesClient as FeasibilityServiceImpl + safe road fallback)
        int n = acts.size();
        int[] reqGap = new int[n];
        int[] visitDur = new int[n];
        int[] startMin = new int[n];

        for (int i = 0; i < n; i++) {
            Activity cur = acts.get(i);
            LocalTime st = cur.getStartTime() != null ? cur.getStartTime() : LocalTime.of(8, 0);
            LocalTime et = cur.getEndTime() != null && cur.getEndTime().isAfter(st) ? cur.getEndTime() : st.plusMinutes(75);
            startMin[i] = st.getHour() * 60 + st.getMinute();
            visitDur[i] = (int) Math.max(40, Math.min(150, Duration.between(st, et).toMinutes()));
            if (i > 0) {
                reqGap[i] = computeRequiredTravelGapMinutes(acts.get(i - 1), cur);
            }
        }

        // Check if required travel gaps already fit as-is
        boolean anyShortGap = false;
        for (int i = 1; i < n; i++) {
            int prevEnd = startMin[i - 1] + visitDur[i - 1];
            if (startMin[i] - prevEnd < reqGap[i]) {
                anyShortGap = true;
                break;
            }
        }
        if (!anyShortGap) {
            return;
        }

        // Simulate shifted end of day; if > 22:15, compact long visit durations down toward 45-60m and start earlier
        int simEnd = startMin[0] + visitDur[0];
        for (int i = 1; i < n; i++) {
            int ns = Math.max(startMin[i], roundUp5(simEnd + reqGap[i] + 5));
            simEnd = ns + visitDur[i];
        }
        if (simEnd > 22 * 60 + 15 && !acts.get(0).isLocked()) {
            startMin[0] = Math.min(startMin[0], 7 * 60 + 30);
            for (int i = 0; i < n; i++) {
                if (!acts.get(i).isLocked()) {
                    visitDur[i] = Math.min(visitDur[i], 55);
                }
            }
        }
        // Re-simulate; if still > 22:45 on an extreme multi-stop mountain day, compact to 40m
        simEnd = startMin[0] + visitDur[0];
        for (int i = 1; i < n; i++) {
            int ns = Math.max(startMin[i], roundUp5(simEnd + reqGap[i] + 5));
            simEnd = ns + visitDur[i];
        }
        if (simEnd > 22 * 60 + 45 && !acts.get(0).isLocked()) {
            startMin[0] = Math.min(startMin[0], 7 * 60);
            for (int i = 0; i < n; i++) {
                if (!acts.get(i).isLocked()) {
                    visitDur[i] = Math.min(visitDur[i], 40);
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
            int sm = startMin[i];
            if (prevEndMin >= 0 && sm < prevEndMin + reqGap[i]) {
                sm = roundUp5(prevEndMin + reqGap[i] + 5);
            }
            int em = sm + visitDur[i];
            if (em > 23 * 60 + 30) {
                em = 23 * 60 + 30;
                sm = Math.min(sm, em - 30);
            }
            if (sm >= 0 && sm < 24 * 60 && em > sm && em < 24 * 60) {
                cur.setStartTime(LocalTime.of(sm / 60, sm % 60));
                cur.setEndTime(LocalTime.of(em / 60, em % 60));
                prevEndMin = em;
            }
        }
    }

    /**
     * Ensures every multi-day itinerary ends Day d (1 <= d < totalDays) at a nearby hotel / guest-house
     * ("nhà nghỉ / khách sạn") and starts Day d+1 from that exact overnight stop, without needing to
     * retrain the QLoRA model. Reuses the previous night's hotel when the traveler stays in the same area
     * (<= 6 km), or switches to a hotel in the new area when moving across districts/towns.
     */
    private void applyOvernightLodgingContinuity(Trip trip) {
        if (trip == null || trip.getDays() == null || trip.getDays().size() < 2) {
            return;
        }
        String destination = trip.getDestination() == null ? "" : trip.getDestination().trim();
        List<ItineraryDay> days = new ArrayList<>(trip.getDays());
        days.sort(Comparator.comparingInt(d -> d.getDayNumber() == null ? 1 : d.getDayNumber()));

        Activity prevNightStay = null;

        for (int i = 0; i < days.size() - 1; i++) {
            ItineraryDay currDay = days.get(i);
            ItineraryDay nextDay = days.get(i + 1);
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

            // If Day d already ends with a lodging/rest stop: keep if locked or still near the preceding stop
            if (FeasibilityServiceImpl.isRestActivity(lastAct, null)) {
                if (lastAct.isLocked() || currActs.size() == 1) {
                    stayAct = lastAct;
                } else {
                    Activity beforeStay = currActs.get(currActs.size() - 2);
                    LatLng bLoc = locOf(beforeStay);
                    LatLng sLoc = locOf(lastAct);
                    if (bLoc == null || sLoc == null || bLoc.haversineKm(sLoc) <= 10.0) {
                        stayAct = lastAct;
                    } else {
                        currDay.getActivities().remove(lastAct);
                        currActs.remove(currActs.size() - 1);
                        lastAct = beforeStay;
                    }
                }
            }

            if (stayAct == null) {
                LatLng anchorLoc = locOf(lastAct);
                String areaHint = CandidatePlace.areaOf(lastAct.getAddress());

                CandidatePlace chosenStay = null;
                if (prevNightStay != null) {
                    LatLng prevStayLoc = locOf(prevNightStay);
                    if (anchorLoc != null && prevStayLoc != null && anchorLoc.haversineKm(prevStayLoc) <= 6.0) {
                        chosenStay = new CandidatePlace(
                                prevNightStay.getPlaceId(),
                                prevNightStay.getPlaceName(),
                                "khách sạn, nhà nghỉ",
                                "HOTEL",
                                destination,
                                prevNightStay.getAddress(),
                                null,
                                "00:00-23:59",
                                prevStayLoc.latitude(),
                                prevStayLoc.longitude(),
                                BigDecimal.ZERO,
                                new BigDecimal("4.5")
                        );
                    }
                }
                if (chosenStay == null && candidateService != null) {
                    chosenStay = candidateService.findNearbyLodging(destination, anchorLoc, areaHint, dNum, Set.of());
                }
                if (chosenStay == null) {
                    chosenStay = buildFallbackLodgingCandidate(destination, anchorLoc, areaHint);
                }
                ensureCandidatePlacesInDb(List.of(chosenStay));

                Activity checkIn = new Activity();
                checkIn.setPlaceId(chosenStay.placeId());
                checkIn.setPlaceName(limit(chosenStay.name(), 200));
                checkIn.setAddress(limit(chosenStay.address(), 300));
                if (chosenStay.latitude() != null && chosenStay.longitude() != null) {
                    checkIn.setLatitude(BigDecimal.valueOf(chosenStay.latitude()).setScale(7, RoundingMode.HALF_UP));
                    checkIn.setLongitude(BigDecimal.valueOf(chosenStay.longitude()).setScale(7, RoundingMode.HALF_UP));
                }
                int travelGap = computeRequiredTravelGapMinutes(lastAct, checkIn);
                LocalTime prevEnd = lastAct.getEndTime() != null ? lastAct.getEndTime()
                        : (lastAct.getStartTime() != null ? lastAct.getStartTime().plusMinutes(60) : LocalTime.of(20, 0));
                int prevEndMin = prevEnd.getHour() * 60 + prevEnd.getMinute();
                int startMin = Math.max(20 * 60 + 30, roundUp5(prevEndMin + travelGap));
                if (startMin > 23 * 60 + 20) {
                    startMin = Math.min(23 * 60 + 25, Math.max(prevEndMin + 5, 22 * 60 + 30));
                }
                int endMin = Math.min(23 * 60 + 50, startMin + 30);
                if (endMin <= startMin) {
                    endMin = Math.min(23 * 60 + 55, startMin + 15);
                }
                checkIn.setStartTime(LocalTime.of(startMin / 60, startMin % 60));
                checkIn.setEndTime(LocalTime.of(endMin / 60, endMin % 60));
                checkIn.setEstimatedCost(BigDecimal.ZERO);
                checkIn.setReason("Nhận phòng & nghỉ đêm cuối Ngày " + dNum + " (điểm dừng chân cuối ngày)");
                checkIn.setSequence((short) (currActs.size() + 1));
                currDay.addActivity(checkIn);
                renumberDaySequences(currDay);
                stayAct = checkIn;
            }
            prevNightStay = stayAct;

            // Link start of Day (d + 1) to depart from stayAct (yesterday's final overnight stop)
            List<Activity> nextActs = new ArrayList<>(nextDay.getActivities());
            nextActs.sort(Comparator
                    .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                    .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

            // Remove stale unlocked auto-departure stop at the very start of nextDay before re-anchoring
            if (!nextActs.isEmpty()) {
                Activity firstNext = nextActs.get(0);
                boolean isMorningRest = !firstNext.isLocked()
                        && FeasibilityServiceImpl.isRestActivity(firstNext, null)
                        && (firstNext.getStartTime() == null || firstNext.getStartTime().isBefore(LocalTime.of(9, 0)));
                if (isMorningRest) {
                    nextDay.getActivities().remove(firstNext);
                    nextActs.remove(0);
                }
            }

            boolean alreadyStartsAtSameStay = !nextActs.isEmpty()
                    && ((StringUtils.hasText(stayAct.getPlaceId()) && stayAct.getPlaceId().equals(nextActs.get(0).getPlaceId()))
                        || (StringUtils.hasText(stayAct.getPlaceName()) && stayAct.getPlaceName().equalsIgnoreCase(nextActs.get(0).getPlaceName())));

            if (!alreadyStartsAtSameStay) {
                Activity depart = new Activity();
                depart.setPlaceId(stayAct.getPlaceId());
                depart.setPlaceName(stayAct.getPlaceName());
                depart.setAddress(stayAct.getAddress());
                depart.setLatitude(stayAct.getLatitude());
                depart.setLongitude(stayAct.getLongitude());
                depart.setEstimatedCost(BigDecimal.ZERO);
                depart.setReason("Trả phòng / Khởi hành ngày mới từ điểm nghỉ đêm cuối Ngày " + dNum);

                LocalTime depStart = LocalTime.of(7, 30);
                LocalTime depEnd = LocalTime.of(8, 0);
                if (!nextActs.isEmpty() && nextActs.get(0).getStartTime() != null) {
                    int reqToFirst = computeRequiredTravelGapMinutes(depart, nextActs.get(0));
                    int firstStartMin = nextActs.get(0).getStartTime().getHour() * 60 + nextActs.get(0).getStartTime().getMinute();
                    if (nextActs.get(0).isLocked() && firstStartMin - reqToFirst < 8 * 60) {
                        int latestDepEnd = Math.max(6 * 60 + 30, firstStartMin - reqToFirst);
                        depEnd = LocalTime.of(latestDepEnd / 60, latestDepEnd % 60);
                        int depStMin = Math.max(6 * 60, latestDepEnd - 25);
                        depStart = LocalTime.of(depStMin / 60, depStMin % 60);
                    }
                }
                depart.setStartTime(depStart);
                depart.setEndTime(depEnd);
                depart.setSequence((short) 0);
                nextDay.addActivity(depart);
                renumberDaySequences(nextDay);
                alignDayActivitiesForTravelTime(nextDay, destination, List.of(), Map.of());
            }
        }
    }

    private static CandidatePlace buildFallbackLodgingCandidate(String destination, LatLng anchor, String areaHint) {
        LatLng base = anchor != null ? anchor : PlacesClient.knownDestinationCenter(destination);
        Double lat = base != null ? Math.round((base.latitude() + 0.0012) * 1_000_000d) / 1_000_000d : null;
        Double lng = base != null ? Math.round((base.longitude() + 0.0012) * 1_000_000d) / 1_000_000d : null;
        String cleanArea = StringUtils.hasText(areaHint) ? areaHint.trim() : destination;
        String rawSlug = (destination + "_" + cleanArea).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "_");
        if (rawSlug.length() > 55) {
            rawSlug = rawSlug.substring(0, 55);
        }
        String addr = (StringUtils.hasText(areaHint) && !areaHint.trim().equalsIgnoreCase(destination))
                ? areaHint.trim() + ", " + destination
                : destination;
        return new CandidatePlace(
                "stay_" + rawSlug,
                "Khách sạn / Nhà nghỉ khu vực " + cleanArea,
                "khách sạn, nhà nghỉ",
                "HOTEL",
                destination,
                addr,
                "Điểm dừng chân nghỉ đêm tại " + cleanArea,
                "00:00-23:59",
                lat,
                lng,
                BigDecimal.ZERO,
                new BigDecimal("4.5")
        );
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

    private int computeRequiredTravelGapMinutes(Activity fromAct, Activity toAct) {
        LatLng from = locOf(fromAct);
        LatLng to = locOf(toAct);
        if (from == null || to == null || from.equals(to)) {
            return 15;
        }
        if (routesClient != null) {
            try {
                var mins = routesClient.travelMinutes(from, to, TravelMode.DRIVE);
                if (mins.isPresent()) {
                    return Math.max(10, mins.getAsInt());
                }
            } catch (Exception ignored) {
                // Fall back to road Haversine estimate when Geoapify is unconfigured or unreachable
            }
        }
        double dKm = from.haversineKm(to);
        if (dKm < 0.3) {
            return 10;
        }
        return Math.max(20, roundUp5((int) Math.ceil(dKm * 1.65 / 32.0 * 60.0) + 10));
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
