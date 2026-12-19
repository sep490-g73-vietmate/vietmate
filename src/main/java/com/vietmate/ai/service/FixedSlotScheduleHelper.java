package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.dto.LatLng;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Enforces consistent fixed time windows for meals and rest/lodging stops and keeps meal/lodging
 * venues unselected ("Chưa chọn...") on initial AI generation/regeneration so the user actively
 * compares and chooses their preferred restaurant or hotel.
 */
public final class FixedSlotScheduleHelper {

    public static final String PENDING_PREFIX = "PENDING_";
    public static final String PENDING_MEAL_BREAKFAST = "PENDING_MEAL_BREAKFAST";
    public static final String PENDING_MEAL_LUNCH = "PENDING_MEAL_LUNCH";
    public static final String PENDING_MEAL_DINNER = "PENDING_MEAL_DINNER";
    public static final String PENDING_LODGING = "PENDING_LODGING";

    public static final LocalTime BREAKFAST_START = LocalTime.of(7, 30);
    public static final LocalTime BREAKFAST_END = LocalTime.of(8, 30);

    public static final LocalTime LUNCH_START = LocalTime.of(12, 0);
    public static final LocalTime LUNCH_END = LocalTime.of(13, 0);
    public static final LocalTime LONG_NOON_REST_END = LocalTime.of(14, 0);

    public static final LocalTime DINNER_START = LocalTime.of(18, 30);
    public static final LocalTime DINNER_END = LocalTime.of(19, 30);

    public static final LocalTime LODGING_START = LocalTime.of(21, 0);
    public static final LocalTime LODGING_END = LocalTime.of(22, 0);

    private static final Pattern MEAL_TEXT = Pattern.compile(
            "\\b(an sang|an trua|an toi|bua sang|bua trua|bua toi|nha hang|quan an|quan com|com nieu|lau |nuong |buffet|bbq|hai san|dac san|quan bun|quan pho|am thuc)\\b");
    private static final Pattern LODGING_TEXT = Pattern.compile(
            "\\b(khach san|nha nghi|homestay|resort|hostel|villa|motel|luu tru|nghi dem|nhan phong|nghi ngoi)\\b");

    private FixedSlotScheduleHelper() {
    }

    public static boolean isPendingPlaceId(String placeId) {
        return placeId != null && placeId.startsWith(PENDING_PREFIX);
    }

    public static boolean isPendingChoice(String placeId, String placeName) {
        if (isPendingPlaceId(placeId)) {
            return true;
        }
        return placeName != null && placeName.contains("(Chưa chọn");
    }

    /**
     * Returns "BREAKFAST", "LUNCH", "DINNER", "LODGING", or null for regular sightseeing stops.
     */
    public static String slotKindOf(
            String placeId,
            String placeName,
            String details,
            String reason,
            LocalTime startTime) {
        if (PENDING_MEAL_BREAKFAST.equals(placeId)) {
            return "BREAKFAST";
        }
        if (PENDING_MEAL_LUNCH.equals(placeId)) {
            return "LUNCH";
        }
        if (PENDING_MEAL_DINNER.equals(placeId)) {
            return "DINNER";
        }
        if (PENDING_LODGING.equals(placeId) || (placeId != null && placeId.startsWith("stay_"))) {
            return "LODGING";
        }
        // a whole-day place notes "ăn trưa ngay trong khu" but is not a lunch card (Tràng An was squeezed into
        // 12:00 – 13:00 = 60 minutes by this word)
        if (SightTiming.isFullDay(null, placeName)) {
            return null;
        }
        String hay = " " + plain((placeName == null ? "" : placeName) + " "
                + (details == null ? "" : details) + " "
                + (reason == null ? "" : reason)) + " ";
        // Morning checkout/departure from yesterday's hotel is a transit anchor, not an evening lodging check-in
        if ((placeName != null && placeName.startsWith("Khởi hành từ "))
                || hay.contains(" tra phong ")
                || hay.contains(" khoi hanh ngay moi ")) {
            return null;
        }
        if (LODGING_TEXT.matcher(hay).find()) {
            return "LODGING";
        }
        if (MEAL_TEXT.matcher(hay).find()) {
            if (startTime != null) {
                if (startTime.isBefore(LocalTime.of(10, 30))) {
                    return "BREAKFAST";
                }
                if (startTime.isBefore(LocalTime.of(16, 0))) {
                    return "LUNCH";
                }
            }
            return "DINNER";
        }
        return null;
    }

    public static LocalTime fixedStartForKind(String kind) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case "BREAKFAST" -> BREAKFAST_START;
            case "LUNCH" -> LUNCH_START;
            case "DINNER" -> DINNER_START;
            case "LODGING" -> LODGING_START;
            default -> null;
        };
    }

    public static LocalTime fixedEndForKind(String kind) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case "BREAKFAST" -> BREAKFAST_END;
            case "LUNCH" -> LUNCH_END;
            case "DINNER" -> DINNER_END;
            case "LODGING" -> LODGING_END;
            default -> null;
        };
    }

    /**
     * Converts any auto-selected restaurants/hotels in {@code plan} into consistent fixed-time
     * user-selectable slots ("Chưa chọn...") and distributes sightseeing stops cleanly around them.
     */
    public static AiItineraryPlan enforceFixedMealAndLodgingSlots(
            AiItineraryPlan plan,
            String destination,
            int totalDays,
            int nightCount,
            UserPromptConstraints constraints,
            Integer singleRegenDay,
            String scopeName,
            List<CandidatePlace> candidates) {
        return enforceFixedMealAndLodgingSlots(
                plan, destination, totalDays, nightCount, constraints, singleRegenDay, scopeName, candidates, false);
    }

    public static AiItineraryPlan enforceFixedMealAndLodgingSlots(
            AiItineraryPlan plan,
            String destination,
            int totalDays,
            int nightCount,
            UserPromptConstraints constraints,
            Integer singleRegenDay,
            String scopeName,
            List<CandidatePlace> candidates,
            boolean longNoonRest) {
        return enforceFixedMealAndLodgingSlots(plan, destination, totalDays, nightCount, constraints,
                singleRegenDay, scopeName, candidates, longNoonRest, List.of());
    }

    /**
     * @param specialCodes special-request codes of the trip: places added to fill an idle session must respect
     *                     them ({@link SpecialRequestCatalog#allowsFill})
     */
    public static AiItineraryPlan enforceFixedMealAndLodgingSlots(
            AiItineraryPlan plan,
            String destination,
            int totalDays,
            int nightCount,
            UserPromptConstraints constraints,
            Integer singleRegenDay,
            String scopeName,
            List<CandidatePlace> allCandidates,
            boolean longNoonRest,
            java.util.Collection<String> specialCodes) {
        return enforceFixedMealAndLodgingSlots(plan, destination, totalDays, nightCount, constraints,
                singleRegenDay, scopeName, allCandidates, longNoonRest, specialCodes, 6);
    }

    /**
     * @param paceLimit most sights a day for the travel style of the trip
     *                  ({@link FeasibilityRules#maxActivitiesPerDay}), so the plan never breaks the rule the
     *                  feasibility check applies to it (DEF-100)
     */
    public static AiItineraryPlan enforceFixedMealAndLodgingSlots(
            AiItineraryPlan plan,
            String destination,
            int totalDays,
            int nightCount,
            UserPromptConstraints constraints,
            Integer singleRegenDay,
            String scopeName,
            List<CandidatePlace> allCandidates,
            boolean longNoonRest,
            java.util.Collection<String> specialCodes,
            int paceLimit) {

        if (plan == null || plan.days() == null || plan.days().isEmpty()) {
            return plan;
        }
        List<CandidatePlace> candidates = allCandidates == null ? List.of() : allCandidates;
        List<CandidatePlace> fillPool = specialCodes == null || specialCodes.isEmpty() ? candidates
                : candidates.stream().filter(c -> SpecialRequestCatalog.allowsFill(c, specialCodes)).toList();
        // DEF-91: filling idle sessions must not go beyond the daily limit of the special requests
        int dayCap = Math.min(paceLimit,
                SpecialRequestCatalog.maxSightsPerDay(specialCodes == null ? List.of() : specialCodes));
        UserPromptConstraints eff = constraints == null ? UserPromptConstraints.NONE : constraints;
        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);

        List<AiItineraryPlan.PlanDay> outDays = new ArrayList<>(plan.days().size());
        long grandTotal = 0L;
        // Places already in the plan (any day) are never added again when a session is filled up
        java.util.Set<String> usedKeys = new java.util.HashSet<>();
        for (AiItineraryPlan.PlanDay pd0 : plan.days()) {
            if (pd0.activities() != null) {
                pd0.activities().forEach(a -> usedKeys.add(placeKey(a.placeId(), a.placeName())));
            }
        }

        for (int i = 0; i < plan.days().size(); i++) {
            AiItineraryPlan.PlanDay pd = plan.days().get(i);
            int dNum = singleRegenDay != null ? singleRegenDay : (pd.day() != null ? pd.day() : (i + 1));

            LocalTime minStart = eff.earliestStartForDay(dNum, totalDays, singleRegenDay).orElse(null);
            LocalTime maxEnd = eff.latestEndForDay(dNum, totalDays, singleRegenDay).orElse(null);

            boolean onlyMorning = "MORNING".equalsIgnoreCase(scopeName);
            boolean onlyAfternoon = "AFTERNOON".equalsIgnoreCase(scopeName);
            boolean onlyEvening = "EVENING".equalsIgnoreCase(scopeName);

            int dayFloorMin = minStart != null ? toMin(minStart)
                    : (onlyAfternoon ? 12 * 60 : (onlyEvening ? 17 * 60 + 30 : 7 * 60 + 30));
            int dayCeilMin = maxEnd != null ? toMin(maxEnd)
                    : (onlyMorning ? 12 * 60 : (onlyAfternoon ? 18 * 60 : 22 * 60 + 30));

            // Keep only sightseeing stops (never auto-pick specific restaurants or hotels),
            // while recording which meal slots the AI plan originally included
            List<AiItineraryPlan.PlanActivity> sights = new ArrayList<>();
            boolean planHadBreakfast = false;
            boolean planHadLunch = false;
            boolean planHadDinner = false;
            if (pd.activities() != null) {
                for (AiItineraryPlan.PlanActivity a : pd.activities()) {
                    CandidatePlace cp = findCandidate(a, candidates);
                    String kind = slotKindOf(a.placeId(), a.placeName(), null, a.reason(), parseHm(a.startTime()));
                    boolean isMeal = PlanQualityGuard.looksLikeRestaurant(cp, a.placeName(), a.placeType())
                            || "BREAKFAST".equals(kind) || "LUNCH".equals(kind) || "DINNER".equals(kind);
                    boolean isStay = PlanQualityGuard.looksLikeLodging(cp, a.placeName())
                            || "LODGING".equals(kind);
                    if (isMeal) {
                        LocalTime st = parseHm(a.startTime());
                        if ("BREAKFAST".equals(kind) || (st != null && st.isBefore(LocalTime.of(10, 30)))) {
                            planHadBreakfast = true;
                        } else if ("LUNCH".equals(kind) || (st != null && st.isBefore(LocalTime.of(16, 0)))) {
                            planHadLunch = true;
                        } else {
                            planHadDinner = true;
                        }
                    } else if (!isStay) {
                        sights.add(a);
                    }
                }
            }
            boolean hasRestaurantCandidates = candidates != null && candidates.stream().anyMatch(CandidatePlace::isRestaurant);
            // Fallback: if AI returned only restaurants/hotels, pick 1-2 sights from candidates
            if (sights.isEmpty() && candidates != null) {
                for (CandidatePlace cp : candidates) {
                    // DEF-96: never a place that is already on another day; a day without new sights stays free
                    if (!cp.isRestaurant() && !cp.isLodging() && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                            && !usedKeys.contains(placeKey(cp.placeId(), cp.name()))
                            && (onlyEvening ? SightTiming.eveningOk(cp.placeTypeCode(), cp.name(), cp.openHours())
                                    : !SightTiming.eveningOnly(cp.name(), cp.openHours()))) {
                        usedKeys.add(placeKey(cp.placeId(), cp.name()));
                        String defaultSt = onlyAfternoon ? "14:00" : (onlyEvening ? "19:30" : "09:30");
                        String defaultEt = onlyAfternoon ? "16:00" : (onlyEvening ? "21:00" : "11:15");
                        String defaultSes = onlyAfternoon ? "AFTERNOON" : (onlyEvening ? "EVENING" : "MORNING");
                        sights.add(new AiItineraryPlan.PlanActivity(
                                defaultSes, defaultSt, defaultEt, cp.placeId(), cp.name(),
                                cp.ticketPrice() != null ? cp.ticketPrice().longValue() : 0L,
                                "Tham quan & trải nghiệm nổi bật tại " + destination,
                                cp.address(), cp.typeLabel(), cp.latitude(), cp.longitude()));
                        if (sights.size() >= (onlyMorning || onlyAfternoon || onlyEvening ? 1 : 2)) {
                            break;
                        }
                    }
                }
            }

            int earliestSightMin = sights.stream()
                    .mapToInt(s -> parseMinOrDefault(s.startTime(), 9 * 60))
                    .min().orElse(9 * 60);
            int latestSightEndMin = sights.stream()
                    .mapToInt(s -> parseMinOrDefault(s.endTime(), 17 * 60))
                    .max().orElse(17 * 60);

            boolean includeBreakfast = !onlyAfternoon && !onlyEvening
                    && (planHadBreakfast || (dNum >= 2 && hasRestaurantCandidates && dayFloorMin <= 8 * 60))
                    && dayFloorMin <= 8 * 60 + 30 && dayCeilMin >= 9 * 60 + 30;
            boolean includeLunch = !onlyMorning && !onlyEvening
                    // the afternoon is filled up later, so a day that starts in the morning needs its lunch card even
                    // when the AI itself stopped at noon
                    && (planHadLunch || (hasRestaurantCandidates && earliestSightMin < 12 * 60
                            && (latestSightEndMin > 13 * 60 + 30 || (!onlyAfternoon && dayCeilMin >= 15 * 60))))
                    && dayFloorMin <= 12 * 60 + 30 && dayCeilMin >= 13 * 60 + 15;
            boolean includeDinner = !onlyMorning && !onlyAfternoon
                    && (planHadDinner || (hasRestaurantCandidates && (latestSightEndMin >= 17 * 60 || nightCount > 0 && dNum <= nightCount)))
                    && dayFloorMin <= 19 * 60 && dayCeilMin >= 19 * 60 + 30;
            // DEF-106: a day that starts late (the drive to the second destination) has no breakfast card, so it
            // keeps the dinner card; otherwise it would end with one meal only
            if (!includeDinner && !includeBreakfast && includeLunch && minStart != null
                    && dayFloorMin > 8 * 60 + 30 && dayCeilMin >= 19 * 60 + 30) {
                includeDinner = true;
            }
            boolean hasOvernight = nightCount > 0 && dNum >= 1 && dNum <= nightCount;
            boolean includeLodging = hasOvernight && !onlyMorning && !onlyAfternoon && dayCeilMin >= 21 * 60;

            // If a day has NO fixed meal/lodging slots at all (e.g. sights-only half-day or mountain leg),
            // preserve the sights' own times so road travel-time alignment works directly on them!
            if (!includeBreakfast && !includeLunch && !includeDinner && !includeLodging) {
                for (AiItineraryPlan.PlanActivity pa : sights) {
                    if (pa.estimatedCost() != null && pa.estimatedCost() > 0) {
                        grandTotal += pa.estimatedCost();
                    }
                }
                outDays.add(new AiItineraryPlan.PlanDay(pd.day(), pd.theme(), sights));
                continue;
            }

            // Partition sights into morning / afternoon / evening buckets
            List<AiItineraryPlan.PlanActivity> morningSights = new ArrayList<>();
            List<AiItineraryPlan.PlanActivity> afternoonSights = new ArrayList<>();
            List<AiItineraryPlan.PlanActivity> eveningSights = new ArrayList<>();

            for (AiItineraryPlan.PlanActivity s : sights) {
                int origSt = parseMinOrDefault(s.startTime(), 9 * 60);
                if (nightOnly(s, candidates)) {
                    // DEF-101: a night market or walking street only fits the evening slot; otherwise it is left out
                    if (!onlyMorning && !onlyAfternoon && eveningSights.isEmpty() && dayCeilMin >= 20 * 60 + 15) {
                        eveningSights.add(s);
                    }
                } else if (onlyMorning) {
                    morningSights.add(s);
                } else if (onlyAfternoon) {
                    afternoonSights.add(s);
                } else if (onlyEvening) {
                    // An evening re-plan keeps only places that can really be visited after dark
                    if (eveningOk(s, candidates)) {
                        eveningSights.add(s);
                    }
                } else if (origSt < 12 * 60 && dayFloorMin <= 11 * 60) {
                    morningSights.add(s);
                } else if (origSt < 18 * 60 && dayCeilMin >= 14 * 60 + 30) {
                    afternoonSights.add(s);
                } else if (dayCeilMin >= 20 * 60 + 15 && eveningSights.isEmpty() && eveningOk(s, candidates)) {
                    eveningSights.add(s);
                } else {
                    // A daytime-only place (mountain, waterfall, cable car, museum…) never goes to the evening
                    afternoonSights.add(s);
                }
            }

            // Rebalance if morning has too many and afternoon is empty
            if (!onlyMorning && morningSights.size() > 2 && afternoonSights.isEmpty() && dayCeilMin >= 15 * 60) {
                afternoonSights.add(morningSights.remove(morningSights.size() - 1));
            }
            if (morningSights.size() > 2) {
                morningSights = new ArrayList<>(morningSights.subList(0, 2));
            }
            if (afternoonSights.size() > 2) {
                afternoonSights = new ArrayList<>(afternoonSights.subList(0, 2));
            }
            if (eveningSights.size() > 1) {
                eveningSights = new ArrayList<>(eveningSights.subList(0, 1));
            }

            // DEF-105: an evening re-plan always tries to bring an evening place, not only the two cards again
            if (onlyEvening && eveningSights.isEmpty()) {
                for (CandidatePlace cp : fillPool) {
                    if (!cp.isRestaurant() && !cp.isLodging()
                            && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                            && !usedKeys.contains(placeKey(cp.placeId(), cp.name()))
                            && SightTiming.eveningOk(cp.placeTypeCode(), cp.name(), cp.openHours())) {
                        usedKeys.add(placeKey(cp.placeId(), cp.name()));
                        eveningSights.add(new AiItineraryPlan.PlanActivity("EVENING", null, null, cp.placeId(), cp.name(),
                                cp.ticketPrice() != null ? cp.ticketPrice().longValue() : 0L,
                                "Phù hợp dạo chơi buổi tối.", cp.address(), cp.typeLabel(), cp.latitude(), cp.longitude()));
                        break;
                    }
                }
            }
            // After a day on an island nobody drives back 40 km for a walk in town
            if (!eveningSights.isEmpty() && !onlyEvening) {
                LatLng dusk = lastCoord(afternoonSights, candidates, lastCoord(morningSights, candidates, null));
                LatLng night = lastCoord(eveningSights, candidates, null);
                if (dusk != null && night != null && dusk.haversineKm(night) > 15.0) {
                    eveningSights.clear();
                }
            }
            while (morningSights.size() + afternoonSights.size() + eveningSights.size() > dayCap) {
                if (afternoonSights.size() > 1) {
                    afternoonSights.remove(afternoonSights.size() - 1);
                } else if (morningSights.size() > 1) {
                    morningSights.remove(morningSights.size() - 1);
                } else {
                    break;
                }
            }

            // A place that needs most of the day (Bà Nà, VinWonders, an island…) takes the whole daytime:
            // lunch is eaten inside, no other sight is squeezed in around it
            AiItineraryPlan.PlanActivity fullDaySight = null;
            if (!onlyMorning && !onlyAfternoon && !onlyEvening) {
                List<AiItineraryPlan.PlanActivity> daytime = new ArrayList<>(morningSights);
                daytime.addAll(afternoonSights);
                for (AiItineraryPlan.PlanActivity s : daytime) {
                    if (SightTiming.isFullDay(typeOf(s, candidates), s.placeName())) {
                        fullDaySight = s;
                        break;
                    }
                }
            }
            if (fullDaySight != null) {
                morningSights = new ArrayList<>(List.of(fullDaySight));
                afternoonSights = new ArrayList<>();
            }

            List<AiItineraryPlan.PlanActivity> dayActs = new ArrayList<>();

            // 1. Fixed Breakfast (07:30 - 08:30)
            LatLng firstSightLoc = firstCoord(sights, candidates, destCenter);
            String firstArea = firstAreaHint(sights, candidates, destination);
            if (includeBreakfast) {
                dayActs.add(buildPendingSlot(
                        "MORNING",
                        fmt(BREAKFAST_START),
                        fmt(BREAKFAST_END),
                        PENDING_MEAL_BREAKFAST,
                        "Ăn sáng (Chưa chọn quán)",
                        firstArea,
                        destination,
                        firstSightLoc,
                        "Khung giờ ăn sáng cố định 07:30 – 08:30. Nhấn vào chặng này để xem gợi ý các quán ăn sáng gần lộ trình và chủ động lựa chọn."));
            }

            // 2. Morning Sights in [max(dayFloorMin, 08:45 if breakfast else dayFloorMin), 11:45]
            int mStart = includeBreakfast ? Math.max(dayFloorMin, 8 * 60 + 45) : dayFloorMin;
            if (fullDaySight != null) {
                // Whole daytime at one place; lunch inside, so no lunch card and no afternoon sights
                includeLunch = false;
                int fdEnd = Math.min(includeDinner ? 17 * 60 + 45 : dayCeilMin, mStart + 9 * 60);
                if (fdEnd - mStart >= 120) {
                    String why = (StringUtils.hasText(fullDaySight.reason()) ? fullDaySight.reason().trim() + " " : "")
                            + "Điểm này cần gần trọn ngày, ăn trưa ngay trong khu.";
                    dayActs.add(new AiItineraryPlan.PlanActivity("MORNING", fmtMin(mStart), fmtMin(fdEnd),
                            fullDaySight.placeId(), fullDaySight.placeName(), fullDaySight.estimatedCost(), why,
                            fullDaySight.address(), fullDaySight.placeType(), fullDaySight.latitude(), fullDaySight.longitude()));
                }
            } else {
                int mEnd = includeLunch ? 11 * 60 + 45 : Math.min(12 * 60 + 30, dayCeilMin);
                fillIdleWindow(morningSights, mEnd - mStart, fillPool, usedKeys, destination,
                        roomLeft(morningSights, dayCap, morningSights, afternoonSights, eveningSights));
                placeSightsInWindow(dayActs, morningSights, mStart, mEnd, "MORNING", candidates);
            }

            // 3. Fixed Lunch (12:00 - 13:00, or 12:00 - 14:00 when longNoonRest is active)
            LocalTime effectiveLunchEnd = longNoonRest ? LONG_NOON_REST_END : LUNCH_END;
            if (includeLunch) {
                // Lunch is eaten near the place visited just before it, not half-way to the afternoon place
                LatLng lunchLoc = lastCoord(morningSights, candidates,
                        firstCoord(afternoonSights, candidates, firstSightLoc));
                String lunchArea = !afternoonSights.isEmpty()
                        ? firstAreaHint(afternoonSights, candidates, destination)
                        : firstArea;
                String lunchNote = longNoonRest
                        ? "Khung giờ ăn trưa & nghỉ trưa dài cố định 12:00 – 14:00 (theo yêu cầu nghỉ trưa dài). Nhấn để so sánh nhà hàng gần lộ trình và tự chọn."
                        : "Khung giờ ăn trưa cố định 12:00 – 13:00. Nhấn để so sánh đặc điểm các nhà hàng gần điểm tham quan và chốt quán ăn.";
                dayActs.add(buildPendingSlot(
                        "AFTERNOON",
                        fmt(LUNCH_START),
                        fmt(effectiveLunchEnd),
                        PENDING_MEAL_LUNCH,
                        longNoonRest ? "Ăn trưa & nghỉ ngơi (Chưa chọn nhà hàng)" : "Ăn trưa (Chưa chọn nhà hàng)",
                        lunchArea,
                        destination,
                        lunchLoc,
                        lunchNote));
            }

            // 4. Afternoon Sights in [13:15 (or 14:15 for longNoonRest), 18:15 (or dayCeilMin)]
            int afterLunchMin = longNoonRest ? 14 * 60 + 15 : 13 * 60 + 15;
            int aStart = includeLunch ? afterLunchMin : Math.max(dayFloorMin, 13 * 60);
            int aEnd = includeDinner ? 18 * 60 + 15 : dayCeilMin;
            if (fullDaySight == null && !onlyMorning && !onlyEvening) {
                fillIdleWindow(afternoonSights, aEnd - aStart, fillPool, usedKeys, destination,
                        roomLeft(afternoonSights, dayCap, morningSights, afternoonSights, eveningSights));
            }
            placeSightsInWindow(dayActs, afternoonSights, aStart, aEnd, "AFTERNOON", candidates);

            // 5. Fixed Dinner (18:30 - 19:30)
            LatLng lastDaySightLoc = lastCoord(afternoonSights.isEmpty() ? sights : afternoonSights, candidates, firstSightLoc);
            String eveningArea = !afternoonSights.isEmpty()
                    ? firstAreaHint(afternoonSights, candidates, destination)
                    : firstArea;
            if (includeDinner) {
                dayActs.add(buildPendingSlot(
                        "EVENING",
                        fmt(DINNER_START),
                        fmt(DINNER_END),
                        PENDING_MEAL_DINNER,
                        "Ăn tối (Chưa chọn nhà hàng)",
                        eveningArea,
                        destination,
                        lastDaySightLoc,
                        "Khung giờ ăn tối cố định 18:30 – 19:30. Nhấn để xem các nhà hàng đặc sản kèm đặc điểm nổi bật và tự chọn."));
            }

            // 6. Optional Evening Sight in [19:45, 20:45]
            int eStart = includeDinner ? 19 * 60 + 45 : Math.max(dayFloorMin, 19 * 60);
            int eEnd = includeLodging ? 20 * 60 + 45 : dayCeilMin;
            placeSightsInWindow(dayActs, eveningSights, eStart, eEnd, "EVENING", candidates);

            // 7. Fixed Lodging / Rest (21:00 - 22:00) on overnight days
            if (includeLodging) {
                LatLng stayLoc = !eveningSights.isEmpty()
                        ? lastCoord(eveningSights, candidates, lastDaySightLoc)
                        : lastDaySightLoc;
                dayActs.add(buildPendingSlot(
                        "EVENING",
                        fmt(LODGING_START),
                        fmt(LODGING_END),
                        PENDING_LODGING,
                        "Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)",
                        eveningArea,
                        destination,
                        stayLoc,
                        "Khung giờ nghỉ ngơi cố định 21:00 – 22:00 cuối Ngày " + dNum
                                + ". Nhấn để so sánh khách sạn, homestay, nhà nghỉ gần lộ trình và chủ động lựa chọn."));
            }

            for (AiItineraryPlan.PlanActivity pa : dayActs) {
                if (pa.estimatedCost() != null && pa.estimatedCost() > 0) {
                    grandTotal += pa.estimatedCost();
                }
            }
            outDays.add(new AiItineraryPlan.PlanDay(pd.day(), pd.theme(), dayActs));
        }

        return new AiItineraryPlan(plan.title(), plan.summary(), outDays, grandTotal, plan.notes());
    }

    /**
     * Lays the sights of one session out inside [winStart, winEnd]. Each sight gets the usual stay of its
     * kind ({@link SightTiming#typicalMinutes}): a small temple is not stretched over two hours, a beach is
     * not cut to 45 minutes. Spare time is shared out up to 1.4 × the usual stay; what does not fit is left out.
     */
    private static void placeSightsInWindow(
            List<AiItineraryPlan.PlanActivity> out,
            List<AiItineraryPlan.PlanActivity> sights,
            int winStart,
            int winEnd,
            String session,
            List<CandidatePlace> candidates) {
        int totalAvail = winEnd - winStart;
        if (sights.isEmpty() || totalAvail < 40) {
            return;
        }
        int gap = 20;
        int count = sights.size();
        int[] dur = new int[count];
        int sum = 0;
        for (int k = 0; k < count; k++) {
            dur[k] = Math.max(40, SightTiming.typicalMinutes(typeOf(sights.get(k), candidates), sights.get(k).placeName()));
            sum += dur[k];
        }
        int free = totalAvail - sum - gap * (count - 1);
        if (free > 0) {
            for (int k = 0; k < count && free > 0; k++) {
                int extra = Math.min(free, (int) Math.round(dur[k] * 0.4));
                dur[k] += extra;
                free -= extra;
            }
        }
        int cur = winStart;
        for (int k = 0; k < count; k++) {
            AiItineraryPlan.PlanActivity act = sights.get(k);
            CandidatePlace cp = findCandidate(act, candidates);
            int sStart = cur;
            int sMaxEnd = winEnd;

            // Respect known opening hours [open, close]
            LocalTime[] oc = SightTiming.openClose(cp != null ? cp.openHours() : null);
            if (oc != null && oc[1].isAfter(oc[0])) {
                int openMin = oc[0].getHour() * 60 + oc[0].getMinute();
                int closeMin = oc[1].getHour() * 60 + oc[1].getMinute();
                sStart = Math.max(sStart, openMin);
                sMaxEnd = Math.min(sMaxEnd, closeMin);
            }
            // Respect known midday lunch break (nghỉ trưa)
            LocalTime[] nb = SightTiming.noonBreak(act.placeName());
            if (nb != null) {
                int breakStart = nb[0].getHour() * 60 + nb[0].getMinute();
                int breakEnd = nb[1].getHour() * 60 + nb[1].getMinute();
                if ("MORNING".equals(session)) {
                    sMaxEnd = Math.min(sMaxEnd, breakStart);
                } else if ("AFTERNOON".equals(session)) {
                    sStart = Math.max(sStart, breakEnd);
                }
            }
            // Weekly highland markets (chợ phiên) operate in the morning only
            if (SightTiming.isMorningOnlyMarket(act.placeName())) {
                if (!"MORNING".equals(session)) {
                    continue;
                }
                sMaxEnd = Math.min(sMaxEnd, 12 * 60);
            }
            if (sMaxEnd - sStart < 40) {
                continue;   // this sight does not fit inside its open window
            }
            int et = Math.min(sMaxEnd, sStart + dur[k]);
            out.add(copyWithTime(act, session, fmtMin(sStart), fmtMin(et)));
            cur = et + gap;
        }
    }

    /**
     * Adds unused sights from the candidate list while a session would stay idle for an hour or more,
     * preferring the place nearest to the sights already in the session (at most 5 km away).
     */
    static final double FILL_RADIUS_KM = 5.0;
    static final double FILL_RADIUS_WIDE_KM = 10.0;

    private static boolean fillable(CandidatePlace cp, String destination, java.util.Set<String> usedKeys) {
        return !cp.isRestaurant() && !cp.isLodging() && cp.latitude() != null && cp.longitude() != null
                && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                && !SightTiming.isFullDay(cp.placeTypeCode(), cp.name())
                && !SightTiming.eveningOnly(cp.name(), cp.openHours())
                && SightTiming.allowedDaysOfWeek(cp.name()).isEmpty()
                && !usedKeys.contains(placeKey(cp.placeId(), cp.name()));
    }

    static void fillIdleWindow(
            List<AiItineraryPlan.PlanActivity> session,
            int windowMinutes,
            List<CandidatePlace> candidates,
            java.util.Set<String> usedKeys,
            String destination) {
        fillIdleWindow(session, windowMinutes, candidates, usedKeys, destination, 3);
    }

    /**
     * Most sights this session may hold: 3, and never more than what the daily limit leaves once every sight of
     * the day (morning, afternoon and the evening one) is counted (DEF-91).
     */
    @SafeVarargs
    static int roomLeft(List<AiItineraryPlan.PlanActivity> session, int dayCap,
            List<AiItineraryPlan.PlanActivity>... daySessions) {
        int used = 0;
        for (List<AiItineraryPlan.PlanActivity> s : daySessions) {
            used += s.size();
        }
        return Math.min(3, session.size() + Math.max(0, dayCap - used));
    }

    static void fillIdleWindow(
            List<AiItineraryPlan.PlanActivity> session,
            int windowMinutes,
            List<CandidatePlace> candidates,
            java.util.Set<String> usedKeys,
            String destination,
            int maxSession) {
        if (candidates == null || candidates.isEmpty() || windowMinutes < 60) {
            return;
        }
        while (session.size() < maxSession) {
            int planned = 0;
            for (AiItineraryPlan.PlanActivity s : session) {
                planned += SightTiming.typicalMinutes(typeOf(s, candidates), s.placeName()) + 20;
            }
            if (windowMinutes - planned < 60) {
                return;
            }
            LatLng anchor = lastCoord(session, candidates, null);
            CandidatePlace best = null;
            double bestKm = Double.MAX_VALUE;
            // nearest place within 5 km; outer sights (a lake or a pagoda out of town) often have none, then 10 km
            double limitKm = FILL_RADIUS_KM;
            if (anchor != null && candidates.stream().noneMatch(cp -> fillable(cp, destination, usedKeys)
                    && cp.latitude() != null && anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) <= FILL_RADIUS_KM)) {
                limitKm = FILL_RADIUS_WIDE_KM;
            }
            for (CandidatePlace cp : candidates) {
                if (!fillable(cp, destination, usedKeys)) {
                    continue;
                }
                if (SightTiming.typicalMinutes(cp.placeTypeCode(), cp.name()) > windowMinutes - planned) {
                    continue;
                }
                double km = anchor == null ? 0 : anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
                if (anchor != null && km > limitKm) {
                    continue;
                }
                if (km < bestKm) {
                    bestKm = km;
                    best = cp;
                }
            }
            if (best == null) {
                return;
            }
            usedKeys.add(placeKey(best.placeId(), best.name()));
            session.add(new AiItineraryPlan.PlanActivity(
                    "MORNING", null, null, best.placeId(), best.name(),
                    best.ticketPrice() != null ? best.ticketPrice().longValue() : 0L,
                    anchor != null ? "Gần điểm trước (~" + Math.round(bestKm * 10) / 10.0 + " km), tiện ghé thêm."
                            : "Tiện đường trong ngày, đáng ghé thăm.",
                    best.address(), best.typeLabel(), best.latitude(), best.longitude()));
        }
    }

    private static boolean nightOnly(AiItineraryPlan.PlanActivity a, List<CandidatePlace> candidates) {
        CandidatePlace cp = findCandidate(a, candidates);
        return SightTiming.eveningOnly(a.placeName(), cp != null ? cp.openHours() : null);
    }

    private static boolean eveningOk(AiItineraryPlan.PlanActivity a, List<CandidatePlace> candidates) {
        CandidatePlace cp = findCandidate(a, candidates);
        return SightTiming.eveningOk(cp != null ? cp.placeTypeCode() : a.placeType(), a.placeName(),
                cp != null ? cp.openHours() : null);
    }

    private static String typeOf(AiItineraryPlan.PlanActivity a, List<CandidatePlace> candidates) {
        CandidatePlace cp = findCandidate(a, candidates);
        return cp != null && cp.placeTypeCode() != null ? cp.placeTypeCode() : a.placeType();
    }

    private static String placeKey(String placeId, String name) {
        return StringUtils.hasText(placeId) ? "id:" + placeId : "n:" + plain(name);
    }

    private static AiItineraryPlan.PlanActivity copyWithTime(
            AiItineraryPlan.PlanActivity a, String session, String st, String et) {
        return new AiItineraryPlan.PlanActivity(
                session, st, et, a.placeId(), a.placeName(), a.estimatedCost(),
                a.reason(), a.address(), a.placeType(), a.latitude(), a.longitude());
    }

    private static AiItineraryPlan.PlanActivity buildPendingSlot(
            String session,
            String startTime,
            String endTime,
            String pendingPlaceId,
            String title,
            String areaHint,
            String destination,
            LatLng approxLoc,
            String reason) {
        String cleanArea = StringUtils.hasText(areaHint) ? areaHint.trim() : destination;
        String addr = (!cleanArea.isEmpty() && !cleanArea.equalsIgnoreCase(destination))
                ? "Khu vực " + cleanArea + ", " + destination + " (vị trí ước tính trước khi chọn)"
                : "Khu vực " + destination + " (vị trí ước tính trước khi chọn)";
        Double lat = approxLoc != null ? approxLoc.latitude() : null;
        Double lng = approxLoc != null ? approxLoc.longitude() : null;
        String type = PENDING_LODGING.equals(pendingPlaceId) ? "HOTEL" : "RESTAURANT";
        return new AiItineraryPlan.PlanActivity(
                session, startTime, endTime, pendingPlaceId, title, 0L, reason, addr, type, lat, lng);
    }

    private static CandidatePlace findCandidate(AiItineraryPlan.PlanActivity a, List<CandidatePlace> candidates) {
        if (candidates == null || a == null) {
            return null;
        }
        for (CandidatePlace c : candidates) {
            if (a.placeId() != null && a.placeId().equals(c.placeId())) {
                return c;
            }
            if (a.placeName() != null && c.name() != null && plain(a.placeName()).equals(plain(c.name()))) {
                return c;
            }
        }
        return null;
    }

    private static LatLng firstCoord(List<AiItineraryPlan.PlanActivity> acts, List<CandidatePlace> cands, LatLng fallback) {
        for (AiItineraryPlan.PlanActivity a : acts) {
            if (a.latitude() != null && a.longitude() != null) {
                return new LatLng(a.latitude(), a.longitude());
            }
            CandidatePlace cp = findCandidate(a, cands);
            if (cp != null && cp.latitude() != null && cp.longitude() != null) {
                return new LatLng(cp.latitude(), cp.longitude());
            }
        }
        return fallback;
    }

    private static LatLng lastCoord(List<AiItineraryPlan.PlanActivity> acts, List<CandidatePlace> cands, LatLng fallback) {
        for (int i = acts.size() - 1; i >= 0; i--) {
            AiItineraryPlan.PlanActivity a = acts.get(i);
            if (a.latitude() != null && a.longitude() != null) {
                return new LatLng(a.latitude(), a.longitude());
            }
            CandidatePlace cp = findCandidate(a, cands);
            if (cp != null && cp.latitude() != null && cp.longitude() != null) {
                return new LatLng(cp.latitude(), cp.longitude());
            }
        }
        return fallback;
    }

    private static LatLng midpointCoord(LatLng a, LatLng b, LatLng fallback) {
        if (a != null && b != null) {
            return new LatLng((a.latitude() + b.latitude()) / 2.0, (a.longitude() + b.longitude()) / 2.0);
        }
        return a != null ? a : (b != null ? b : fallback);
    }

    private static String firstAreaHint(List<AiItineraryPlan.PlanActivity> acts, List<CandidatePlace> cands, String destination) {
        for (AiItineraryPlan.PlanActivity a : acts) {
            String area = CandidatePlace.areaOf(a.address());
            if (StringUtils.hasText(area)) {
                return area;
            }
            CandidatePlace cp = findCandidate(a, cands);
            if (cp != null) {
                area = CandidatePlace.areaOf(cp.address());
                if (StringUtils.hasText(area)) {
                    return area;
                }
            }
        }
        return destination == null ? "" : destination.trim();
    }

    private static int toMin(LocalTime t) {
        return t.getHour() * 60 + t.getMinute();
    }

    private static LocalTime parseHm(String hhmm) {
        if (hhmm == null || !hhmm.trim().matches("\\d{1,2}:\\d{2}")) {
            return null;
        }
        String[] p = hhmm.trim().split(":");
        int h = Integer.parseInt(p[0]);
        int m = Integer.parseInt(p[1]);
        return (h >= 0 && h <= 23 && m >= 0 && m <= 59) ? LocalTime.of(h, m) : null;
    }

    private static int parseMinOrDefault(String hhmm, int def) {
        LocalTime t = parseHm(hhmm);
        return t != null ? toMin(t) : def;
    }

    private static String fmt(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    private static String fmtMin(int mins) {
        int clamped = Math.max(0, Math.min(23 * 60 + 55, mins));
        return String.format("%02d:%02d", clamped / 60, clamped % 60);
    }

    private static String plain(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
