package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.place.dto.LatLng;

import java.text.Normalizer;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministic quality rules around the AI itinerary (UC041, UC042, BR-04):
 * what the model may choose from and
 * what is kept from its answer. The fine-tuned model still repeats restaurants,
 * puts a restaurant or a hotel in a
 * sightseeing slot and picks a city name as a "place"; these rules fix that
 * without another (slow) model call.
 *
 * <ul>
 * <li>{@link #cleanCandidates}: no city / ward / district names, no generic
 * "Khách sạn / Nhà nghỉ khu vực …"
 * placeholders, one entry per name, one sight per map point, and no place
 * without coordinates while enough
 * places with coordinates are left.</li>
 * <li>{@link #enforce}: a sight at most once per trip, a restaurant only in a
 * meal slot (breakfast / lunch / dinner, at
 * most {@value #MEAL_MAX_MINUTES} minutes, at most 3 a day) and not twice when
 * another restaurant is free, a hotel
 * only as the last stop of a day. A broken slot gets the nearest unused
 * candidate of the right kind, otherwise
 * it is removed.</li>
 * </ul>
 */
public final class PlanQualityGuard {

    public static final int MEAL_MAX_MINUTES = 90;
    public static final int CAFE_MAX_MINUTES = 45;
    private static final double SAME_POINT_KM = 0.04;

    // Checked on the lower-case name WITH marks: without them "Quán …" (eatery) and
    // "Quận …" (district) look alike.
    private static final Pattern ADMIN_PREFIX = Pattern.compile(
            "^(thành phố|tp\\.?|tỉnh|huyện|quận|phường|xã|thị xã|thị trấn|đặc khu)\\s+\\S.*");
    private static final Pattern GENERIC_STAY = Pattern.compile("^khach san\\s*/\\s*nha nghi khu vuc.*");
    private static final Pattern LODGING_WORDS = Pattern.compile(
            ".*\\b(khach san|nha nghi|homestay|hotel|resort|hostel|villa|motel|guest ?house|can ho dich vu)\\b.*");
    private static final Pattern FOOD_WORDS = Pattern.compile(
            ".*\\b(nha hang|quan an|quan nuong|quan lau|buffet|com nieu|bbq|restaurant|quan bun|quan pho|quan com)\\b.*");
    private static final Pattern CAFE_WORDS = Pattern.compile(
            ".*\\b(tiem ca phe|quan ca phe|ca phe|cafe|coffee|tra sua|tiem tra)\\b.*");
    private static final Pattern DAYTIME_ONLY_SIGHT_WORDS = Pattern.compile(
            ".*\\b(ba na|nui than tai|cu lao cham|fansipan|ma pi leng|vinwonders|safari|hon tam|hon mun|cap treo|suoi khoang|vuon quoc gia|khu bao ton|khu du lich sinh thai|thac |deo |nui |dao |rung |bai bien|bai sao|bai dai).*");
    private static final double EVENING_MAX_DISTANCE_KM = 15.0;

    private PlanQualityGuard() {
    }

    // ------------------------------------------------------------------ names

    /**
     * Lower case, no Vietnamese marks, single spaces: "Thành phố Đà Lạt" gives
     * "thanh pho da lat".
     */
    public static String plain(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        n = n.replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
        return n.replaceAll("\\s+", " ").trim();
    }

    /**
     * Compact alphanumeric ASCII key for deduplicating names that differ only in whitespace,
     * punctuation, casing, or Vietnamese marks (e.g. "AnhTUẤN" vs "Anh TUẤN").
     */
    public static String compactNameKey(String s) {
        String p = plain(s);
        String compact = p.replaceAll("[^a-z0-9]+", "");
        return compact.isEmpty() ? p : compact;
    }

    /**
     * A city, province, district, ward or the destination itself, not a place to
     * visit or to stay at.
     */
    public static boolean isAdministrativeName(String name, String destination) {
        String n = plain(name);
        if (n.isEmpty()) {
            return true;
        }
        String d = plain(destination);
        if (!d.isEmpty()
                && (n.equals(d) || n.equals("thanh pho " + d) || n.equals("tp " + d) || n.equals("tinh " + d))) {
            return true;
        }
        String lower = Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").trim();
        return ADMIN_PREFIX.matcher(lower).matches();
    }

    /**
     * The "Khách sạn / Nhà nghỉ khu vực …" placeholder made when no real hotel was
     * found.
     */
    public static boolean isGenericStay(String name) {
        return GENERIC_STAY.matcher(plain(name)).matches();
    }

    public static boolean looksLikeLodging(CandidatePlace c, String name) {
        return (c != null && c.isLodging()) || LODGING_WORDS.matcher(" " + plain(name) + " ").matches();
    }

    public static boolean looksLikeRestaurant(CandidatePlace c, String name, String placeType) {
        if (c != null) {
            return c.isRestaurant();
        }
        String t = plain(placeType);
        return t.contains("nha hang") || t.contains("quan an") || t.contains("restaurant")
                || FOOD_WORDS.matcher(" " + plain(name) + " ").matches();
    }

    /**
     * True for coffee shops / tea houses ("Tiệm cà phê Túi Mơ To", placeType = CAFE), while excluding
     * genuine attractions such as museums ("Bảo tàng Thế giới Cà phê") or tea hills ("Đồi chè Cầu Đất").
     */
    public static boolean looksLikeCafe(CandidatePlace c, String name, String placeType) {
        String pName = " " + plain(name) + " ";
        if (pName.contains(" bao tang ") || pName.contains(" doi che ") || pName.contains(" lang ca phe ")) {
            return false;
        }
        if (c != null && "CAFE".equalsIgnoreCase(c.placeTypeCode())) {
            return true;
        }
        String pType = plain(placeType);
        if ("cafe".equals(pType) || pType.contains("quan ca phe") || pType.contains("tiem ca phe")) {
            return true;
        }
        return CAFE_WORDS.matcher(pName).matches();
    }

    // ------------------------------------------------------------------ candidates

    /**
     * Cleans the candidate list before it goes into the prompt. Keeps the input
     * order (the ranking of
     * {@link PlaceCandidateService}).
     *
     * @param days number of days of the trip, used to decide whether places without
     *             coordinates can be dropped
     */
    public static List<CandidatePlace> cleanCandidates(List<CandidatePlace> input, String destination, int days) {
        if (input == null || input.isEmpty()) {
            return input == null ? List.of() : input;
        }
        // The place database can hold one sight twice (an old seed row and a checked row); keep the copy
        // that carries the most facts (opening hours, ticket price, map point) so the timing rules can apply.
        java.util.Map<String, CandidatePlace> best = new java.util.HashMap<>();
        for (CandidatePlace c : input) {
            if (c != null) {
                best.merge(plain(c.name()), c, (old, neu) -> facts(neu) > facts(old) ? neu : old);
            }
        }
        List<CandidatePlace> kept = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (CandidatePlace raw : input) {
            if (raw == null || isAdministrativeName(raw.name(), destination) || isGenericStay(raw.name())) {
                continue;
            }
            String key = plain(raw.name());
            if (!names.add(key)) {
                continue;
            }
            CandidatePlace c = best.getOrDefault(key, raw);
            if (!c.isRestaurant() && !c.isLodging() && kept.stream().anyMatch(k -> sameSightOtherName(k, c))) {
                continue;
            }
            if (!c.isRestaurant() && !c.isLodging() && hasPoint(c)) {
                LatLng p = point(c);
                boolean samePoint = kept.stream()
                        .filter(k -> !k.isRestaurant() && !k.isLodging() && hasPoint(k))
                        .anyMatch(k -> point(k).haversineKm(p) < SAME_POINT_KM);
                if (samePoint) {
                    continue; // two names on one map point: a duplicate or a wrong geocode
                }
            }
            kept.add(c);
        }
        long sightsWithPoint = kept.stream().filter(c -> hasPoint(c) && !c.isRestaurant() && !c.isLodging()).count();
        long mealsWithPoint = kept.stream().filter(c -> hasPoint(c) && c.isRestaurant()).count();
        int d = Math.max(1, days);
        if (sightsWithPoint >= Math.min(d * 2 + 1, 12) && mealsWithPoint >= Math.min(d, 3)) {
            kept.removeIf(c -> !hasPoint(c) && !c.isLodging());
        }
        return kept;
    }

    /** "Cầu Đi Bộ Gỗ Lim" and "Cầu đi bộ gỗ Lim Sông Hương": one name inside the other, less than 1 km apart. */
    public static boolean sameSightOtherName(CandidatePlace a, CandidatePlace b) {
        if (a.isRestaurant() || a.isLodging() || !hasPoint(a) || !hasPoint(b)) {
            return false;
        }
        String x = " " + plain(a.name()) + " ";
        String y = " " + plain(b.name()) + " ";
        String shorter = x.length() <= y.length() ? x : y;
        int words = shorter.trim().split(" ").length;
        return words >= 2 && (x.contains(y) || y.contains(x))
                && point(a).haversineKm(point(b)) < (words >= 3 ? 1.0 : 0.4);
    }

    /** How many timing facts a candidate carries: opening hours count most, then the ticket price and the point. */
    private static int facts(CandidatePlace c) {
        int n = 0;
        if (c.openHours() != null && !c.openHours().isBlank()) {
            n += 4;
        }
        if (c.ticketPrice() != null) {
            n += 2;
        }
        if (hasPoint(c)) {
            n += 1;
        }
        return n;
    }

    // ------------------------------------------------------------------ plan

    /**
     * Applies the slot rules to the model's answer.
     *
     * @param alreadyUsed plain names of places already used on days that are not
     *                    part of this plan (partial
     *                    regeneration); empty for a new itinerary
     */
    public static AiItineraryPlan enforce(AiItineraryPlan plan, List<CandidatePlace> candidates, String destination,
            Collection<String> alreadyUsed) {
        if (plan == null || plan.days().isEmpty()) {
            return plan;
        }
        List<CandidatePlace> pool = candidates == null ? List.of() : candidates;
        Map<String, CandidatePlace> byId = new HashMap<>();
        Map<String, CandidatePlace> byName = new HashMap<>();
        Map<String, CandidatePlace> byCanonical = new HashMap<>();
        for (CandidatePlace c : pool) {
            if (c.placeId() != null) {
                byId.putIfAbsent(c.placeId(), c);
            }
            byName.putIfAbsent(plain(c.name()), c);
            String canon = VietnameseTextNormalizer.canonicalPlaceKey(c.name());
            if (!canon.isEmpty()) {
                byCanonical.putIfAbsent(canon, c);
            }
        }
        Set<String> usedSights = new HashSet<>();
        Map<String, Integer> mealUse = new LinkedHashMap<>();
        int cafesUsed = 0;
        if (alreadyUsed != null) {
            alreadyUsed.forEach(n -> usedSights.add(plain(n)));
        }

        List<AiItineraryPlan.PlanDay> outDays = new ArrayList<>();
        int dayIndex = 0;
        for (AiItineraryPlan.PlanDay day : plan.days()) {
            boolean finalDay = ++dayIndex == plan.days().size();
            List<AiItineraryPlan.PlanActivity> acts = day.activities();
            List<AiItineraryPlan.PlanActivity> out = new ArrayList<>();
            int mealsToday = 0;
            Set<Integer> mealSlotsToday = new HashSet<>();
            LatLng last = null;
            for (int i = 0; i < acts.size(); i++) {
                AiItineraryPlan.PlanActivity a = acts.get(i);
                CandidatePlace c = a.placeId() != null && byId.containsKey(a.placeId())
                        ? byId.get(a.placeId())
                        : byName.get(plain(a.placeName()));
                if (c == null && a.placeName() != null) {
                    c = byCanonical.get(VietnameseTextNormalizer.canonicalPlaceKey(a.placeName()));
                }
                String name = a.placeName() != null ? a.placeName() : (c != null ? c.name() : null);
                // Requirement 2.9: Strict Grounding Guard — reject/replace any place not grounded in the RAG candidate pool
                boolean ungroundedPlace = !pool.isEmpty()
                        && c == null
                        && !FixedSlotScheduleHelper.isPendingPlaceId(a.placeId())
                        && !(a.placeId() != null && a.placeId().startsWith("stay_"));
                // a hotel may close a day with a night after it; the final day has no night
                boolean lastOfDay = i == acts.size() - 1 && !finalDay;
                LocalTime start = time(a.startTime());
                LocalTime end = time(a.endTime());

                boolean eveningSlot = start != null && !start.isBefore(LocalTime.of(17, 30));
                AiItineraryPlan.PlanActivity chosen = a;
                if (ungroundedPlace) {
                    if (looksLikeRestaurant(null, name, a.placeType()) && inMealWindow(start)
                            && mealsToday < 3 && !mealSlotsToday.contains(mealSlot(start))) {
                        chosen = replaceWithMeal(a, pool, mealUse, last, destination);
                    } else {
                        chosen = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                    }
                } else if (looksLikeLodging(c, name) && !isAdministrativeName(name, destination)) {
                    if (!lastOfDay) {
                        // a hotel is not a sightseeing stop; the overnight stay is added after the last
                        // stop
                        chosen = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                    }
                } else if (isAdministrativeName(name, destination) || isGenericStay(name)) {
                    chosen = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                } else if (looksLikeRestaurant(c, name, a.placeType())) {
                    String key = plain(name);
                    if (!inMealWindow(start) || mealsToday >= 3 || mealSlotsToday.contains(mealSlot(start))) {
                        chosen = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                    } else if (mealUse.getOrDefault(key, 0) > 0) {
                        AiItineraryPlan.PlanActivity other = replaceWithMeal(a, pool, mealUse, last, destination);
                        chosen = other != null ? other : a;
                    }
                } else {
                    boolean isCafe = looksLikeCafe(c, name, a.placeType());
                    if (usedSights.contains(plain(name))) {
                        chosen = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                    } else if (isCafe && cafesUsed >= 1) {
                        // Cap cafes to at most 1 across the entire trip; replace extra cafes with real sights
                        AiItineraryPlan.PlanActivity nonCafe = replaceWithSight(a, pool, usedSights, last, destination, eveningSlot);
                        if (nonCafe != null) {
                            chosen = nonCafe;
                        }
                    } else if (eveningSlot && isDaytimeOnlyOrFarSight(c, name, last)) {
                        chosen = replaceWithSight(a, pool, usedSights, last, destination, true);
                    }
                }
                if (chosen == null) {
                    continue; // nothing suitable left: drop the slot, the travel-time step closes the gap
                }
                CandidatePlace cc = byId.getOrDefault(chosen.placeId(),
                        byName.getOrDefault(plain(chosen.placeName()),
                                byCanonical.get(VietnameseTextNormalizer.canonicalPlaceKey(chosen.placeName()))));
                if (cc != null && (chosen.placeId() == null || !cc.placeId().equals(chosen.placeId()))) {
                    chosen = fromCandidate(chosen, cc,
                            chosen.estimatedCost() != null ? chosen.estimatedCost() : 0L,
                            chosen.reason());
                }
                boolean meal = looksLikeRestaurant(cc, chosen.placeName(), chosen.placeType())
                        && !looksLikeLodging(cc, chosen.placeName());
                if (meal) {
                    mealsToday++;
                    mealSlotsToday.add(mealSlot(time(chosen.startTime())));
                    mealUse.merge(plain(chosen.placeName()), 1, Integer::sum);
                    if (start != null && end != null && end.isAfter(start.plusMinutes(MEAL_MAX_MINUTES))) {
                        chosen = withTimes(chosen, chosen.startTime(), fmt(start.plusMinutes(MEAL_MAX_MINUTES)));
                    }
                } else if (!looksLikeLodging(cc, chosen.placeName())) {
                    usedSights.add(plain(chosen.placeName()));
                    if (looksLikeCafe(cc, chosen.placeName(), chosen.placeType())) {
                        cafesUsed++;
                        if (start != null && end != null && end.isAfter(start.plusMinutes(CAFE_MAX_MINUTES))) {
                            chosen = withTimes(chosen, chosen.startTime(), fmt(start.plusMinutes(CAFE_MAX_MINUTES)));
                        }
                    }
                }
                LatLng p = cc != null && hasPoint(cc) ? point(cc)
                        : (chosen.latitude() != null && chosen.longitude() != null
                                ? new LatLng(chosen.latitude(), chosen.longitude())
                                : null);
                if (p != null) {
                    last = p;
                }
                out.add(chosen);
            }
            outDays.add(new AiItineraryPlan.PlanDay(day.day(), day.theme(), out));
        }
        return new AiItineraryPlan(plan.title(), plan.summary(), outDays, plan.totalEstimatedCost(), plan.notes());
    }

    /**
     * Breakfast starts 06:00 – 09:30, lunch 10:30 – 14:30, dinner 17:00 – 21:30.
     */
    public static boolean inMealWindow(LocalTime start) {
        if (start == null) {
            return true;
        }
        boolean breakfast = !start.isBefore(LocalTime.of(6, 0)) && !start.isAfter(LocalTime.of(9, 30));
        boolean lunch = !start.isBefore(LocalTime.of(10, 30)) && !start.isAfter(LocalTime.of(14, 30));
        boolean dinner = !start.isBefore(LocalTime.of(17, 0)) && !start.isAfter(LocalTime.of(21, 30));
        return breakfast || lunch || dinner;
    }

    /**
     * 0 breakfast, 1 lunch, 2 dinner, -1 outside the meal windows or unknown time.
     * One restaurant per slot a day.
     */
    static int mealSlot(LocalTime start) {
        if (start == null) {
            return -1;
        }
        if (start.isBefore(LocalTime.of(10, 30))) {
            return 0;
        }
        return start.isBefore(LocalTime.of(16, 0)) ? 1 : 2;
    }

    private static AiItineraryPlan.PlanActivity replaceWithSight(AiItineraryPlan.PlanActivity slot,
            List<CandidatePlace> pool, Set<String> usedSights, LatLng near, String destination) {
        return replaceWithSight(slot, pool, usedSights, near, destination, false);
    }

    private static AiItineraryPlan.PlanActivity replaceWithSight(AiItineraryPlan.PlanActivity slot,
            List<CandidatePlace> pool, Set<String> usedSights, LatLng near, String destination, boolean eveningSlot) {
        List<CandidatePlace> nonCafe = pool.stream()
                .filter(c -> !c.isRestaurant() && !c.isLodging())
                .filter(c -> !looksLikeCafe(c, c.name(), c.placeTypeCode()))
                .filter(c -> !isAdministrativeName(c.name(), destination))
                .filter(c -> !usedSights.contains(plain(c.name())))
                .filter(c -> !eveningSlot || !isDaytimeOnlyOrFarSight(c, c.name(), near))
                .filter(c -> eveningSlot || !SightTiming.eveningOnly(c.name(), c.openHours()))
                .toList();
        CandidatePlace best = nearest(nonCafe, near);
        if (best == null) {
            best = nearest(pool.stream()
                    .filter(c -> !c.isRestaurant() && !c.isLodging())
                    .filter(c -> !isAdministrativeName(c.name(), destination))
                    .filter(c -> !usedSights.contains(plain(c.name())))
                    .filter(c -> !eveningSlot || !isDaytimeOnlyOrFarSight(c, c.name(), near))
                    .toList(), near);
        }
        return best == null ? null
                : fromCandidate(slot, best, best.ticketPrice() == null ? 0L : best.ticketPrice().longValue(),
                        (best.typeLabel() == null || best.typeLabel().startsWith("điểm") ? "Điểm tham quan"
                                : "Điểm " + best.typeLabel())
                                + " gần các điểm khác trong ngày.");
    }

    /**
     * Returns true when a sight is unsuitable for an evening slot (>= 17:30):
     * mountain/island/theme-park/ecotourism
     * attractions (e.g., Bà Nà Hills), places closing by 18:30, or sights >= 15 km
     * from the preceding stop.
     */
    public static boolean isDaytimeOnlyOrFarSight(CandidatePlace c, String name, LatLng near) {
        String p = " " + plain(name) + " ";
        if (DAYTIME_ONLY_SIGHT_WORDS.matcher(p).matches()) {
            return true;
        }
        if (c != null && closesByEvening(c.openHours())) {
            return true;
        }
        return near != null && c != null && hasPoint(c) && point(c).haversineKm(near) >= EVENING_MAX_DISTANCE_KM;
    }

    private static boolean closesByEvening(String openingHours) {
        if (openingHours == null || openingHours.isBlank()) {
            return false;
        }
        String[] parts = openingHours.trim().split("\\s*[-–]\\s*");
        if (parts.length != 2) {
            return false;
        }
        LocalTime close = time(parts[1]);
        return close != null && !close.isAfter(LocalTime.of(18, 30)) && close.isAfter(LocalTime.of(6, 0));
    }

    private static AiItineraryPlan.PlanActivity replaceWithMeal(AiItineraryPlan.PlanActivity slot,
            List<CandidatePlace> pool, Map<String, Integer> mealUse, LatLng near, String destination) {
        CandidatePlace best = nearest(pool.stream()
                .filter(CandidatePlace::isRestaurant)
                .filter(c -> !isAdministrativeName(c.name(), destination))
                .filter(c -> mealUse.getOrDefault(plain(c.name()), 0) == 0)
                .toList(), near);
        return best == null ? null
                : fromCandidate(slot, best, slot.estimatedCost() == null ? 0L : slot.estimatedCost(),
                        "Đổi sang quán khác để bữa ăn không lặp lại.");
    }

    private static CandidatePlace nearest(List<CandidatePlace> options, LatLng near) {
        if (options.isEmpty()) {
            return null;
        }
        if (near == null) {
            return options.stream().filter(PlanQualityGuard::hasPoint).findFirst().orElse(options.get(0));
        }
        return options.stream()
                .min(Comparator.comparingDouble(c -> hasPoint(c) ? point(c).haversineKm(near) : 999.0))
                .orElse(null);
    }

    private static AiItineraryPlan.PlanActivity fromCandidate(AiItineraryPlan.PlanActivity slot, CandidatePlace c,
            long cost, String reason) {
        return new AiItineraryPlan.PlanActivity(slot.session(), slot.startTime(), slot.endTime(), c.placeId(), c.name(),
                cost, reason, c.address(), c.typeLabel(), c.latitude(), c.longitude());
    }

    private static AiItineraryPlan.PlanActivity withTimes(AiItineraryPlan.PlanActivity a, String start, String end) {
        return new AiItineraryPlan.PlanActivity(a.session(), start, end, a.placeId(), a.placeName(), a.estimatedCost(),
                a.reason(), a.address(), a.placeType(), a.latitude(), a.longitude());
    }

    private static boolean hasPoint(CandidatePlace c) {
        return c.latitude() != null && c.longitude() != null;
    }

    private static LatLng point(CandidatePlace c) {
        return new LatLng(c.latitude(), c.longitude());
    }

    private static LocalTime time(String hhmm) {
        if (hhmm == null || !hhmm.trim().matches("\\d{1,2}:\\d{2}")) {
            return null;
        }
        String[] p = hhmm.trim().split(":");
        int h = Integer.parseInt(p[0]);
        int m = Integer.parseInt(p[1]);
        return h > 23 || m > 59 ? null : LocalTime.of(h, m);
    }

    private static String fmt(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }
}
