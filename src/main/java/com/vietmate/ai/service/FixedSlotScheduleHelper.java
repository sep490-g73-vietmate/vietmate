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
        String hay = " " + plain((placeName == null ? "" : placeName) + " "
                + (details == null ? "" : details) + " "
                + (reason == null ? "" : reason)) + " ";
        // Morning departure from yesterday's hotel ("Khởi hành từ ...") is a transit anchor, not an evening lodging choice
        if (placeName != null && placeName.startsWith("Khởi hành từ ")) {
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

        if (plan == null || plan.days() == null || plan.days().isEmpty()) {
            return plan;
        }
        UserPromptConstraints eff = constraints == null ? UserPromptConstraints.NONE : constraints;
        LatLng destCenter = PlacesClient.knownDestinationCenter(destination);

        List<AiItineraryPlan.PlanDay> outDays = new ArrayList<>(plan.days().size());
        long grandTotal = 0L;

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
                    if (!cp.isRestaurant() && !cp.isLodging() && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)) {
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
                    && (planHadLunch || (hasRestaurantCandidates && earliestSightMin < 12 * 60 && latestSightEndMin > 13 * 60 + 30))
                    && dayFloorMin <= 12 * 60 + 30 && dayCeilMin >= 13 * 60 + 15;
            boolean includeDinner = !onlyMorning && !onlyAfternoon
                    && (planHadDinner || (hasRestaurantCandidates && (latestSightEndMin >= 17 * 60 || nightCount > 0 && dNum <= nightCount)))
                    && dayFloorMin <= 19 * 60 && dayCeilMin >= 19 * 60 + 30;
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
                if (onlyMorning) {
                    morningSights.add(s);
                } else if (onlyAfternoon) {
                    afternoonSights.add(s);
                } else if (onlyEvening) {
                    eveningSights.add(s);
                } else if (origSt < 12 * 60 && dayFloorMin <= 11 * 60) {
                    morningSights.add(s);
                } else if (origSt < 18 * 60 && dayCeilMin >= 14 * 60 + 30) {
                    afternoonSights.add(s);
                } else if (dayCeilMin >= 20 * 60 + 15 && eveningSights.isEmpty()) {
                    eveningSights.add(s);
                } else {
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
            int mEnd = includeLunch ? 11 * 60 + 45 : Math.min(12 * 60 + 30, dayCeilMin);
            placeSightsInWindow(dayActs, morningSights, mStart, mEnd, "MORNING");

            // 3. Fixed Lunch (12:00 - 13:00, or 12:00 - 14:00 when longNoonRest is active)
            LocalTime effectiveLunchEnd = longNoonRest ? LONG_NOON_REST_END : LUNCH_END;
            if (includeLunch) {
                LatLng lunchLoc = midpointCoord(
                        lastCoord(morningSights, candidates, null),
                        firstCoord(afternoonSights, candidates, null),
                        firstSightLoc);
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
            placeSightsInWindow(dayActs, afternoonSights, aStart, aEnd, "AFTERNOON");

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
            placeSightsInWindow(dayActs, eveningSights, eStart, eEnd, "EVENING");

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

    private static void placeSightsInWindow(
            List<AiItineraryPlan.PlanActivity> out,
            List<AiItineraryPlan.PlanActivity> sights,
            int winStart,
            int winEnd,
            String session) {
        if (sights.isEmpty() || winEnd - winStart < 45) {
            return;
        }
        int count = sights.size();
        int totalAvail = winEnd - winStart;
        if (count == 1) {
            int dur = Math.min(135, Math.max(45, totalAvail - 10));
            int st = winStart;
            int et = Math.min(winEnd, st + dur);
            out.add(copyWithTime(sights.get(0), session, fmtMin(st), fmtMin(et)));
            return;
        }
        int gap = 20;
        int perVisit = Math.max(45, Math.min(105, (totalAvail - gap * (count - 1)) / count));
        int cur = winStart;
        for (AiItineraryPlan.PlanActivity s : sights) {
            if (winEnd - cur < 40) {
                break;
            }
            int et = Math.min(winEnd, cur + perVisit);
            out.add(copyWithTime(s, session, fmtMin(cur), fmtMin(et)));
            cur = et + gap;
        }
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
