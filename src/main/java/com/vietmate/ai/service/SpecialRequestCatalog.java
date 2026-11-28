package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.place.dto.LatLng;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Canonical catalog, conflict rules, AI prompt builder, RAG scoring/filtering rules, and post-AI
 * schedule validator for structured special requirements ("Yêu cầu đặc biệt" - Việc 1).
 */
public final class SpecialRequestCatalog {

    /** Codes added for the AI form options of 26/11 (the rest of the table maps to the codes below). */
    public static final String MOTION_SICK = "motion_sick";
    public static final String AVOID_NOON_SUN = "avoid_noon_sun";
    public static final String SUNRISE_SUNSET = "sunrise_sunset";
    public static final String LATE_NIGHT = "late_night";
    public static final String EXTRA_RESERVE = "extra_reserve";
    public static final String CHECKOUT = "checkout";
    public static final String DRESS_CODE = "dress_code";

    /** Stored form of the ticked options (trips.ai_options): valid codes joined by commas, null when none. */
    public static String joinCodes(java.util.Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        String joined = String.join(",", normalizeLenient(codes));
        return joined.isEmpty() ? null : (joined.length() <= 500 ? joined : joined.substring(0, joined.lastIndexOf(',', 500)));
    }

    /** Reads trips.ai_options back; unknown codes are dropped. */
    public static List<String> splitCodes(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        return normalizeLenient(java.util.Arrays.asList(stored.split(",")));
    }

    public enum Group {
        COMPANION("Người đi cùng", "👨‍👩‍👧‍👦"),
        HEALTH_PACE("Sức khỏe và nhịp độ", "🌿"),
        DIET("Ăn uống", "🍜"),
        INTEREST("Sở thích", "🎯"),
        BUDGET("Ngân sách", "💰"),
        TRANSPORT("Di chuyển", "🚗"),
        OTHER("Khác", "⚡");

        private final String labelVi;
        private final String icon;

        Group(String labelVi, String icon) {
            this.labelVi = labelVi;
            this.icon = icon;
        }

        public String labelVi() {
            return labelVi;
        }

        public String icon() {
            return icon;
        }
    }

    public record OptionItem(
            String code,
            Group group,
            String labelVi,
            String promptInstruction,
            List<String> ragBoostKeywords
    ) {
        public String groupCode() {
            return group.name();
        }

        public String groupLabelVi() {
            return group.labelVi();
        }
    }

    public record OptionGroupView(
            String code,
            String labelVi,
            String icon,
            List<OptionItem> options
    ) {
    }

    public enum ConflictSeverity {
        BLOCK,
        WARN
    }

    public record ConflictRule(
            String codeA,
            String codeB,
            ConflictSeverity severity,
            String messageVi
    ) {
    }

    private static final Map<String, OptionItem> OPTIONS_BY_CODE = buildOptions();
    private static final List<ConflictRule> CONFLICT_RULES = buildConflictRules();

    private SpecialRequestCatalog() {
    }

    public static List<OptionItem> allOptions() {
        return List.copyOf(OPTIONS_BY_CODE.values());
    }

    public static OptionItem findOption(String code) {
        if (code == null) {
            return null;
        }
        return OPTIONS_BY_CODE.get(code.trim().toLowerCase());
    }

    public static boolean isValidCode(String code) {
        return findOption(code) != null;
    }

    public static List<OptionGroupView> groupedOptions() {
        List<OptionGroupView> groups = new ArrayList<>();
        for (Group g : Group.values()) {
            List<OptionItem> items = OPTIONS_BY_CODE.values().stream()
                    .filter(o -> o.group() == g)
                    .toList();
            groups.add(new OptionGroupView(g.name(), g.labelVi(), g.icon(), items));
        }
        return List.copyOf(groups);
    }

    public static List<ConflictRule> conflictRules() {
        return CONFLICT_RULES;
    }

    /**
     * Validates that all submitted codes exist in the fixed catalog and do not violate any hard
     * ({@link ConflictSeverity#BLOCK}) conflict rule. Returns deduplicated lowercase codes.
     */
    public static List<String> validateAndNormalize(Collection<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            return List.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String raw : rawCodes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String c = raw.trim().toLowerCase();
            if (!OPTIONS_BY_CODE.containsKey(c)) {
                throw new AiRuleException("Mã yêu cầu đặc biệt không hợp lệ: \"" + raw + "\".");
            }
            normalized.add(c);
        }
        for (ConflictRule rule : CONFLICT_RULES) {
            if (rule.severity() == ConflictSeverity.BLOCK
                    && normalized.contains(rule.codeA())
                    && normalized.contains(rule.codeB())) {
                throw new AiRuleException("Hai yêu cầu đặc biệt mâu thuẫn nhau: " + rule.messageVi());
            }
        }
        return List.copyOf(normalized);
    }

    /**
     * Returns soft warning messages ({@link ConflictSeverity#WARN}) for combinations that are allowed
     * with a caution notice.
     */
    public static List<String> detectWarnings(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return List.of();
        }
        Set<String> set = new LinkedHashSet<>();
        codes.forEach(c -> {
            if (c != null && !c.isBlank()) {
                set.add(c.trim().toLowerCase());
            }
        });
        List<String> warnings = new ArrayList<>();
        for (ConflictRule rule : CONFLICT_RULES) {
            if (rule.severity() == ConflictSeverity.WARN
                    && set.contains(rule.codeA())
                    && set.contains(rule.codeB())) {
                warnings.add(rule.messageVi());
            }
        }
        return List.copyOf(warnings);
    }

    /**
     * Infers a relaxed travel style when companion/health codes require a gentle pace.
     */
    public static TripTravelStyle inferredTravelStyle(Collection<String> codes) {
        Set<String> set = toSet(codes);
        if (set.contains("relaxed_pace") || set.contains("limit_walking") || set.contains("elderly")
                || set.contains("baby_stroller") || set.contains("pregnant") || set.contains("wheelchair")
                || set.contains("long_noon_rest")) {
            return TripTravelStyle.RELAXED;
        }
        return null;
    }

    public static boolean hasLongNoonRest(Collection<String> codes) {
        return toSet(codes).contains("long_noon_rest");
    }

    /**
     * Usage (a): Formats selected codes into an explicit Vietnamese constraint section for the AI prompt.
     */
    public static String toPromptDirective(Collection<String> codes) {
        List<String> valid = normalizeLenient(codes);
        if (valid.isEmpty()) {
            return "";
        }
        List<String> labels = new ArrayList<>(valid.size());
        List<String> instructions = new ArrayList<>(valid.size());
        for (String code : valid) {
            OptionItem item = OPTIONS_BY_CODE.get(code);
            if (item != null) {
                labels.add(item.labelVi());
                instructions.add(item.promptInstruction());
            }
        }
        return "YÊU CẦU ĐẶC BIỆT ĐÃ CHỌN (" + String.join(", ", labels) + "): "
                + String.join(" ", instructions);
    }

    /**
     * Usage (b): Checks whether a candidate place satisfies hard suitability pre-filters for the selected codes
     * during RAG retrieval.
     */
    /**
     * May this place be added by code to fill an idle session (FixedSlotScheduleHelper)? Same filter as the
     * candidate search, and no steep / stair place for elderly, stairs, wheelchair, stroller or pregnancy requests
     * (enforceOnPlan already removed such places from the AI plan; filling must not bring them back).
     */
    public static boolean allowsFill(CandidatePlace candidate, Collection<String> codes) {
        Set<String> set = toSet(codes);
        if (set.isEmpty() || candidate == null) {
            return true;
        }
        if (!passesRagPreFilter(candidate, null, codes)) {
            return false;
        }
        boolean limitedMobility = set.contains("elderly") || set.contains("avoid_stairs")
                || set.contains("wheelchair") || set.contains("baby_stroller") || set.contains("pregnant");
        PlaceDocument meta = PlaceMetadataExtractor.fromCandidate(candidate);
        return !(limitedMobility && meta.hasAttribute("steep_or_stairs") && !meta.hasAttribute("cable_car"));
    }

    public static boolean passesRagPreFilter(CandidatePlace candidate, PlaceDocument doc, Collection<String> codes) {
        Set<String> set = toSet(codes);
        if (set.isEmpty() || candidate == null) {
            return true;
        }
        PlaceDocument meta = doc != null ? doc : PlaceMetadataExtractor.fromCandidate(candidate);

        // Wheelchair: exclude steep mountains, caves, waterfalls, or multi-hundred-step climbs without cable car
        if (set.contains("wheelchair") && meta.hasAttribute("steep_or_stairs") && !meta.hasAttribute("cable_car")) {
            return false;
        }
        // Avoid stairs: exclude extreme trekking/mountain-pass/cave climbs
        if (set.contains("avoid_stairs") && meta.hasAttribute("extreme_climb")) {
            return false;
        }
        // Motion sickness: exclude winding mountain passes ("đèo", Mã Pì Lèng, Hải Vân, Ô Quy Hồ, Hẻm Tu Sản...)
        if (set.contains(MOTION_SICK) && isWindingPass(candidate.name())) {
            return false;
        }
        // Seafood allergy: exclude dedicated seafood restaurants
        if (set.contains("allergy_seafood") && candidate.isRestaurant() && meta.hasAttribute("seafood_heavy")) {
            return false;
        }
        // Budget saving: exclude high-ticket luxury theme parks/venues (> 500,000 VND/ticket) when saving is chosen
        if (set.contains("budget_saving") && candidate.ticketPrice() != null
                && candidate.ticketPrice().longValue() > 500_000L) {
            return false;
        }
        // Kids / elderly / pregnant / stroller without explicit nightlife interest: exclude bars/pubs/nightclubs
        if ((set.contains("kids") || set.contains("baby_stroller") || set.contains("pregnant") || set.contains("elderly"))
                && !set.contains("nightlife") && meta.hasAttribute("adult_nightlife")) {
            return false;
        }
        return true;
    }

    /**
     * Usage (b): Computes an additive RAG ranking bonus/penalty in [-0.25, +0.30] based on selected codes.
     */
    public static double computeRagPreferenceBoost(CandidatePlace candidate, PlaceDocument doc, Collection<String> codes) {
        Set<String> set = toSet(codes);
        if (set.isEmpty() || candidate == null) {
            return 0.0;
        }
        PlaceDocument meta = doc != null ? doc : PlaceMetadataExtractor.fromCandidate(candidate);
        double bonus = 0.0;

        if (set.contains("elderly") || set.contains("avoid_stairs") || set.contains("limit_walking") || set.contains("pregnant")) {
            if (meta.hasAttribute("suitable_elderly")) {
                bonus += 0.10;
            }
            if (meta.hasAttribute("steep_or_stairs")) {
                bonus -= set.contains("avoid_stairs") ? 0.20 : 0.12;
            }
        }
        if (set.contains("kids") || set.contains("baby_stroller")) {
            if (meta.hasAttribute("suitable_kids")) {
                bonus += 0.12;
            }
            if (set.contains("baby_stroller") && meta.hasAttribute("steep_or_stairs")) {
                bonus -= 0.15;
            }
        }
        if (set.contains("wheelchair") && meta.hasAttribute("wheelchair_accessible")) {
            bonus += 0.15;
        }
        if (set.contains("vegetarian") && meta.hasAttribute("vegetarian_friendly")) {
            bonus += candidate.isRestaurant() ? 0.25 : 0.08;
        }
        if (set.contains("halal") && meta.hasAttribute("halal_friendly")) {
            bonus += 0.25;
        }
        if (set.contains("local_food") && candidate.isRestaurant() && meta.hasAttribute("local_specialty")) {
            bonus += 0.12;
        }
        if (set.contains("indoor_rain") && meta.hasAttribute("indoor")) {
            bonus += 0.16;
        }
        if (set.contains("avoid_crowds") && meta.hasAttribute("crowded_hotspot")) {
            bonus -= 0.12;
        }
        if (set.contains("budget_saving")) {
            if ("FREE".equals(meta.priceTier()) || "SAVING".equals(meta.priceTier())) {
                bonus += 0.10;
            } else if ("LUXURY".equals(meta.priceTier())) {
                bonus -= 0.18;
            }
        } else if (set.contains("budget_luxury") && "LUXURY".equals(meta.priceTier())) {
            bonus += 0.12;
        }

        // Interest boosts
        if (set.contains("culture_history") && ("HISTORIC_SITE".equalsIgnoreCase(meta.placeType())
                || "MUSEUM".equalsIgnoreCase(meta.placeType()) || "CULTURE".equalsIgnoreCase(meta.placeType()))) {
            bonus += 0.14;
        }
        if (set.contains("nature") && ("NATURE".equalsIgnoreCase(meta.placeType()) || "PARK".equalsIgnoreCase(meta.placeType()))) {
            bonus += 0.14;
        }
        if (set.contains("beach") && "BEACH".equalsIgnoreCase(meta.placeType())) {
            bonus += 0.18;
        }
        if (set.contains("spiritual") && "RELIGIOUS_SITE".equalsIgnoreCase(meta.placeType())) {
            bonus += 0.16;
        }
        if (set.contains("shopping") && "MARKET".equalsIgnoreCase(meta.placeType())) {
            bonus += 0.15;
        }
        if (set.contains("photo_checkin") && meta.hasAttribute("scenic_photo")) {
            bonus += 0.10;
        }
        if (set.contains(SUNRISE_SUNSET) && meta.hasAttribute("scenic_photo")) {
            bonus += 0.16;
        }
        if (set.contains(AVOID_NOON_SUN) && meta.hasAttribute("indoor")) {
            bonus += 0.15;
        }
        if (set.contains(MOTION_SICK)) {
            if (meta.hasAttribute("steep_or_stairs")) {
                bonus -= 0.16;
            } else if (meta.hasAttribute("suitable_elderly")) {
                bonus += 0.08;
            }
        }
        if (set.contains("nightlife") && meta.hasAttribute("evening_vibrant")) {
            bonus += 0.14;
        }

        return Math.max(-0.25, Math.min(0.30, bonus));
    }

    /**
     * Usage (c): Post-AI schedule validation & deterministic repair based on selected special request codes:
     * <ul>
     *   <li>Prevents consecutive steep/stair/climb stops when {@code elderly}, {@code avoid_stairs},
     *       {@code limit_walking}, {@code pregnant}, or {@code baby_stroller} is selected.</li>
     *   <li>Replaces steep/inaccessible stops completely when {@code wheelchair} is selected.</li>
     *   <li>Caps daily sightseeing density when {@code relaxed_pace} or {@code limit_walking} is selected.</li>
     *   <li>Replaces distant outlier sights (> 12 km from day cluster) when {@code nearby_cluster} is selected.</li>
     * </ul>
     */
    public static AiItineraryPlan enforceOnPlan(
            AiItineraryPlan plan,
            Collection<String> rawCodes,
            List<CandidatePlace> candidates,
            String destination) {

        Set<String> codes = toSet(rawCodes);
        if (plan == null || plan.days() == null || plan.days().isEmpty() || codes.isEmpty()) {
            return plan;
        }

        List<CandidatePlace> pool = candidates == null ? List.of() : candidates;
        Map<String, CandidatePlace> byId = new LinkedHashMap<>();
        Map<String, CandidatePlace> byName = new LinkedHashMap<>();
        for (CandidatePlace c : pool) {
            if (c.placeId() != null) {
                byId.putIfAbsent(c.placeId(), c);
            }
            if (c.name() != null) {
                byName.putIfAbsent(PlanQualityGuard.plain(c.name()), c);
            }
        }

        Set<String> usedSightKeys = new LinkedHashSet<>();
        for (AiItineraryPlan.PlanDay d : plan.days()) {
            if (d.activities() == null) {
                continue;
            }
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                CandidatePlace cp = resolveCandidate(a, byId, byName);
                if (!PlanQualityGuard.looksLikeRestaurant(cp, a.placeName(), a.placeType())
                        && !PlanQualityGuard.looksLikeLodging(cp, a.placeName())) {
                    usedSightKeys.add(PlanQualityGuard.plain(a.placeName()));
                }
            }
        }

        boolean preventConsecutiveSteep = codes.contains("elderly") || codes.contains("avoid_stairs")
                || codes.contains("limit_walking") || codes.contains("pregnant")
                || codes.contains("baby_stroller") || codes.contains("wheelchair");
        boolean forbidAnySteep = codes.contains("wheelchair") || codes.contains("avoid_stairs");
        boolean capSightsRelaxed = codes.contains("relaxed_pace");
        boolean capSightsModerate = codes.contains("limit_walking") || codes.contains("elderly")
                || codes.contains("pregnant") || codes.contains(MOTION_SICK);
        int maxSightsPerDay = capSightsRelaxed ? 2 : (capSightsModerate ? 3 : 6);
        boolean enforceTightCluster = codes.contains("nearby_cluster") || codes.contains(MOTION_SICK);
        boolean motionSick = codes.contains(MOTION_SICK);
        boolean avoidNoonSun = codes.contains(AVOID_NOON_SUN);
        boolean sunriseSunset = codes.contains(SUNRISE_SUNSET);
        boolean checkout = codes.contains(CHECKOUT);
        boolean dressCode = codes.contains(DRESS_CODE);

        List<AiItineraryPlan.PlanDay> newDays = new ArrayList<>(plan.days().size());
        long grandTotal = 0L;
        boolean hasScenicStopInTrip = false;

        int dayIdx = 0;
        for (AiItineraryPlan.PlanDay day : plan.days()) {
            boolean isFinalDay = (++dayIdx == plan.days().size()) && plan.days().size() >= 2;
            List<AiItineraryPlan.PlanActivity> rawActs = day.activities() == null ? List.of() : day.activities();
            List<AiItineraryPlan.PlanActivity> dayOut = new ArrayList<>(rawActs.size());
            boolean prevSightWasSteep = false;
            int sightsToday = 0;
            LatLng dayAnchor = null;
            LatLng prevSightLoc = null;

            for (AiItineraryPlan.PlanActivity a : rawActs) {
                CandidatePlace cp = resolveCandidate(a, byId, byName);
                boolean isMeal = PlanQualityGuard.looksLikeRestaurant(cp, a.placeName(), a.placeType())
                        || FixedSlotScheduleHelper.isPendingPlaceId(a.placeId());
                boolean isStay = PlanQualityGuard.looksLikeLodging(cp, a.placeName());

                if (isMeal || isStay) {
                    if (isMeal && codes.contains("allergy_seafood") && cp != null
                            && PlaceMetadataExtractor.fromCandidate(cp).hasAttribute("seafood_heavy")) {
                        CandidatePlace safeFood = pool.stream()
                                .filter(CandidatePlace::isRestaurant)
                                .filter(r -> !PlaceMetadataExtractor.fromCandidate(r).hasAttribute("seafood_heavy"))
                                .findFirst()
                                .orElse(null);
                        if (safeFood != null) {
                            a = replaceActivityWith(a, safeFood, "Đổi sang nhà hàng phù hợp dị ứng hải sản.");
                        }
                    }
                    dayOut.add(a);
                    if (a.estimatedCost() != null && a.estimatedCost() > 0) {
                        grandTotal += a.estimatedCost();
                    }
                    continue;
                }

                // Sightseeing stop
                if (sightsToday >= maxSightsPerDay) {
                    continue; // Drop excess sights so pace stays comfortable
                }

                PlaceDocument meta = cp != null
                        ? PlaceMetadataExtractor.fromCandidate(cp)
                        : PlaceMetadataExtractor.fromNameAndType(a.placeName(), a.placeType(), a.address());
                boolean isSteep = meta.hasAttribute("steep_or_stairs");

                boolean needsReplacement = false;
                String replaceReason = null;
                boolean requireIndoor = false;
                double clusterLimitKm = (checkout && isFinalDay) ? 8.0 : (enforceTightCluster ? 10.0 : 999.0);

                if (forbidAnySteep && isSteep && !meta.hasAttribute("cable_car")) {
                    needsReplacement = true;
                    replaceReason = "Đổi sang địa điểm bằng phẳng, dễ tiếp cận theo yêu cầu hạn chế bậc thang/xe lăn.";
                } else if (preventConsecutiveSteep && prevSightWasSteep && isSteep) {
                    needsReplacement = true;
                    replaceReason = "Tránh xếp hai điểm leo dốc/bậc thang liên tiếp để đảm bảo sức khỏe đoàn.";
                } else if (motionSick && isWindingPass(a.placeName())) {
                    needsReplacement = true;
                    replaceReason = "Tránh cung đường đèo quanh co do đoàn có người hay say xe.";
                } else if (motionSick && prevSightLoc != null && a.latitude() != null && a.longitude() != null
                        && prevSightLoc.haversineKm(new LatLng(a.latitude(), a.longitude())) > 15.0) {
                    needsReplacement = true;
                    replaceReason = "Đổi sang địa điểm gần hơn để mỗi chặng di chuyển dưới 45 phút (tránh say xe).";
                } else if (dayAnchor != null && a.latitude() != null && a.longitude() != null
                        && dayAnchor.haversineKm(new LatLng(a.latitude(), a.longitude())) > clusterLimitKm) {
                    needsReplacement = true;
                    replaceReason = (checkout && isFinalDay)
                            ? "Ngày cuối ưu tiên điểm gần chỗ nghỉ để tiện trả phòng trước 12:00 và lấy hành lý."
                            : "Ưu tiên địa điểm gần cụm tham quan trong ngày để giảm di chuyển.";
                } else if (avoidNoonSun && overlapsNoonSun(a.startTime(), a.endTime()) && !meta.hasAttribute("indoor")) {
                    needsReplacement = true;
                    requireIndoor = true;
                    replaceReason = "Chọn địa điểm trong nhà khung 11:00 – 15:00 để tránh nắng gắt.";
                }

                AiItineraryPlan.PlanActivity finalAct = a;
                if (needsReplacement) {
                    final LatLng anchorRef = prevSightLoc != null ? prevSightLoc : dayAnchor;
                    final boolean needIndoor = requireIndoor;
                    CandidatePlace accessible = pool.stream()
                            .filter(c -> !c.isRestaurant() && !c.isLodging())
                            .filter(c -> !PlanQualityGuard.looksLikeCafe(c, c.name(), c.placeTypeCode()))
                            .filter(c -> !PlanQualityGuard.isAdministrativeName(c.name(), destination))
                            .filter(c -> !usedSightKeys.contains(PlanQualityGuard.plain(c.name())))
                            .filter(c -> !PlaceMetadataExtractor.fromCandidate(c).hasAttribute("steep_or_stairs"))
                            .filter(c -> !needIndoor || PlaceMetadataExtractor.fromCandidate(c).hasAttribute("indoor"))
                            .filter(c -> passesRagPreFilter(c, null, codes))
                            .min(Comparator.comparingDouble(c -> (anchorRef != null && c.latitude() != null && c.longitude() != null)
                                    ? anchorRef.haversineKm(new LatLng(c.latitude(), c.longitude()))
                                    : 20.0))
                            .orElse(null);

                    if (accessible != null) {
                        finalAct = replaceActivityWith(a, accessible, replaceReason);
                        usedSightKeys.add(PlanQualityGuard.plain(accessible.name()));
                        meta = PlaceMetadataExtractor.fromCandidate(accessible);
                        isSteep = false;
                    } else if (forbidAnySteep && isSteep && !dayOut.isEmpty()) {
                        continue;
                    }
                }

                if (dressCode && isSpiritualPlace(meta.placeType(), finalAct.placeName())) {
                    finalAct = appendReasonNote(finalAct, DRESS_CODE_NOTE);
                }
                if (meta.hasAttribute("scenic_photo")) {
                    hasScenicStopInTrip = true;
                    if (sunriseSunset) {
                        finalAct = appendReasonNote(finalAct, SUNRISE_SUNSET_NOTE);
                    }
                }

                prevSightWasSteep = isSteep;
                sightsToday++;
                if (finalAct.latitude() != null && finalAct.longitude() != null) {
                    LatLng loc = new LatLng(finalAct.latitude(), finalAct.longitude());
                    if (dayAnchor == null) {
                        dayAnchor = loc;
                    }
                    prevSightLoc = loc;
                }
                if (finalAct.estimatedCost() != null && finalAct.estimatedCost() > 0) {
                    grandTotal += finalAct.estimatedCost();
                }
                dayOut.add(finalAct);
            }

            newDays.add(new AiItineraryPlan.PlanDay(day.day(), day.theme(), dayOut));
        }

        // If sunrise_sunset was requested and no scenic stop made it into the plan yet, inject top scenic candidate
        if (sunriseSunset && !hasScenicStopInTrip && !newDays.isEmpty()) {
            CandidatePlace scenic = pool.stream()
                    .filter(c -> !c.isRestaurant() && !c.isLodging())
                    .filter(c -> !PlanQualityGuard.isAdministrativeName(c.name(), destination))
                    .filter(c -> !usedSightKeys.contains(PlanQualityGuard.plain(c.name())))
                    .filter(c -> PlaceMetadataExtractor.fromCandidate(c).hasAttribute("scenic_photo"))
                    .filter(c -> passesRagPreFilter(c, null, codes))
                    .findFirst()
                    .orElse(null);
            if (scenic != null) {
                AiItineraryPlan.PlanDay d0 = newDays.get(0);
                List<AiItineraryPlan.PlanActivity> acts0 = new ArrayList<>(d0.activities());
                int replaceIdx = -1;
                for (int i = acts0.size() - 1; i >= 0; i--) {
                    CandidatePlace cp = resolveCandidate(acts0.get(i), byId, byName);
                    if (!PlanQualityGuard.looksLikeRestaurant(cp, acts0.get(i).placeName(), acts0.get(i).placeType())
                            && !PlanQualityGuard.looksLikeLodging(cp, acts0.get(i).placeName())
                            && !FixedSlotScheduleHelper.isPendingPlaceId(acts0.get(i).placeId())) {
                        replaceIdx = i;
                        break;
                    }
                }
                if (replaceIdx >= 0) {
                    acts0.set(replaceIdx, replaceActivityWith(acts0.get(replaceIdx), scenic, SUNRISE_SUNSET_NOTE));
                } else {
                    acts0.add(new AiItineraryPlan.PlanActivity("AFTERNOON", "16:30", "18:00",
                            scenic.placeId(), scenic.name(),
                            scenic.ticketPrice() != null ? scenic.ticketPrice().longValue() : 0L,
                            SUNRISE_SUNSET_NOTE, scenic.address(), scenic.placeTypeCode(),
                            scenic.latitude(), scenic.longitude()));
                }
                newDays.set(0, new AiItineraryPlan.PlanDay(d0.day(), d0.theme(), acts0));
            }
        }

        return new AiItineraryPlan(plan.title(), plan.summary(), newDays, grandTotal, plan.notes());
    }

    public static final String DRESS_CODE_NOTE =
            "Lưu ý trang phục: Mặc lịch sự, kín đáo khi tham quan điểm tâm linh.";
    public static final String SUNRISE_SUNSET_NOTE =
            "Điểm ngắm bình minh / hoàng hôn đẹp theo yêu cầu.";
    public static final String CHECKOUT_NOTE =
            "Lưu ý trả phòng khách sạn trước 12:00 trưa; ưu tiên điểm gần chỗ nghỉ để tiện lấy hành lý.";

    public static boolean isSpiritualPlace(String placeType, String name) {
        if ("RELIGIOUS_SITE".equalsIgnoreCase(placeType)) {
            return true;
        }
        String p = " " + PlanQualityGuard.plain(name) + " ";
        return p.matches(".*\\b(chua|den|mieu|nha tho|lang|thien vien|thanh that|dinh|tinh xa)\\b.*");
    }

    public static boolean isWindingPass(String name) {
        String p = " " + PlanQualityGuard.plain(name) + " ";
        return p.matches(".*\\b(deo|ma pi leng|o quy ho|khau pha|hai van|long lanh|hem tu san)\\b.*");
    }

    private static boolean overlapsNoonSun(String startHm, String endHm) {
        if (startHm == null || endHm == null || !startHm.matches("\\d{1,2}:\\d{2}") || !endHm.matches("\\d{1,2}:\\d{2}")) {
            return false;
        }
        String[] sp = startHm.split(":");
        String[] ep = endHm.split(":");
        int st = Integer.parseInt(sp[0]) * 60 + Integer.parseInt(sp[1]);
        int et = Integer.parseInt(ep[0]) * 60 + Integer.parseInt(ep[1]);
        return st < 15 * 60 && et > 11 * 60;
    }

    private static AiItineraryPlan.PlanActivity appendReasonNote(AiItineraryPlan.PlanActivity a, String note) {
        String cur = a.reason() == null ? "" : a.reason().trim();
        if (cur.toLowerCase(java.util.Locale.ROOT).contains("trang phục")
                || cur.toLowerCase(java.util.Locale.ROOT).contains("hoàng hôn")
                || cur.contains(note)) {
            return a;
        }
        String merged = cur.isEmpty() ? note : (cur.endsWith(".") ? cur + " " + note : cur + ". " + note);
        return new AiItineraryPlan.PlanActivity(
                a.session(), a.startTime(), a.endTime(), a.placeId(), a.placeName(),
                a.estimatedCost(), merged, a.address(), a.placeType(), a.latitude(), a.longitude());
    }

    private static CandidatePlace resolveCandidate(
            AiItineraryPlan.PlanActivity a,
            Map<String, CandidatePlace> byId,
            Map<String, CandidatePlace> byName) {
        if (a == null) {
            return null;
        }
        if (a.placeId() != null && byId.containsKey(a.placeId())) {
            return byId.get(a.placeId());
        }
        return a.placeName() != null ? byName.get(PlanQualityGuard.plain(a.placeName())) : null;
    }

    private static AiItineraryPlan.PlanActivity replaceActivityWith(
            AiItineraryPlan.PlanActivity slot, CandidatePlace c, String reason) {
        long cost = c.ticketPrice() != null ? c.ticketPrice().longValue() : 0L;
        return new AiItineraryPlan.PlanActivity(
                slot.session(), slot.startTime(), slot.endTime(),
                c.placeId(), c.name(), cost, reason,
                c.address(), c.placeTypeCode(), c.latitude(), c.longitude());
    }

    public static List<String> normalizeLenient(Collection<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String r : rawCodes) {
            if (r == null || r.isBlank()) {
                continue;
            }
            String c = r.trim().toLowerCase();
            if (OPTIONS_BY_CODE.containsKey(c)) {
                out.add(c);
            }
        }
        return List.copyOf(out);
    }

    private static Set<String> toSet(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> s = new LinkedHashSet<>();
        for (String c : codes) {
            if (c != null && !c.isBlank()) {
                s.add(c.trim().toLowerCase());
            }
        }
        return s;
    }

    private static Map<String, OptionItem> buildOptions() {
        Map<String, OptionItem> m = new LinkedHashMap<>();
        // 1. Người đi cùng
        add(m, "elderly", Group.COMPANION, "Có người già",
                "Đoàn có người lớn tuổi: ưu tiên điểm bằng phẳng, không gian thư thái, tuyệt đối không xếp 2 điểm leo dốc/bậc thang liên tiếp.",
                List.of("công viên", "bảo tàng", "chùa", "phố cổ", "hồ"));
        add(m, "kids", Group.COMPANION, "Có trẻ em",
                "Đoàn có trẻ em: ưu tiên điểm vui chơi gia đình, công viên, thủy cung, bãi biển an toàn, tránh nơi nguy hiểm.",
                List.of("công viên", "vui chơi", "bãi biển", "thủy cung", "vườn thú", "bảo tàng"));
        add(m, "baby_stroller", Group.COMPANION, "Có em bé (xe đẩy)",
                "Có em bé dùng xe đẩy: chọn nơi lối đi rộng rãi, bằng phẳng, hạn chế tối đa bậc thang và nắng gắt.",
                List.of("công viên", "bảo tàng", "phố đi bộ", "trung tâm"));
        add(m, "pregnant", Group.COMPANION, "Có người mang thai",
                "Đoàn có phụ nữ mang thai: nhịp độ nhẹ nhàng, tránh leo núi/hang động trơn trượt và tránh di chuyển xa liên tục.",
                List.of("công viên", "hồ", "nghỉ dưỡng", "bảo tàng"));
        add(m, "wheelchair", Group.COMPANION, "Có người khuyết tật/xe lăn",
                "Có người dùng xe lăn: CHỈ chọn địa điểm bằng phẳng dễ tiếp cận (quảng trường, bảo tàng, công viên, cáp treo), loại bỏ điểm leo núi/hang động/nhiều bậc thang.",
                List.of("bảo tàng", "công viên", "quảng trường", "bãi biển", "phố đi bộ"));
        add(m, "pets", Group.COMPANION, "Đi cùng thú cưng",
                "Đi cùng thú cưng: ưu tiên không gian mở ngoài trời, công viên, bãi biển, hồ, đồi cỏ thoáng đãng.",
                List.of("công viên", "bãi biển", "hồ", "đồi", "ngoài trời"));

        // 2. Sức khỏe và nhịp độ
        add(m, "limit_walking", Group.HEALTH_PACE, "Hạn chế đi bộ nhiều",
                "Hạn chế đi bộ nhiều: giảm số điểm tham quan mỗi ngày (tối đa 3 điểm), ưu tiên điểm xe đỗ tận nơi.",
                List.of("quảng trường", "nhà thờ", "bảo tàng", "hồ"));
        add(m, "avoid_stairs", Group.HEALTH_PACE, "Tránh leo dốc/bậc thang",
                "Tránh leo dốc và bậc thang cao: không chọn đỉnh núi leo bộ, hang sâu hay thác dốc đứng.",
                List.of("bảo tàng", "công viên", "bãi biển", "hồ", "phố cổ"));
        add(m, "relaxed_pace", Group.HEALTH_PACE, "Lịch trình thong thả (ít điểm mỗi ngày)",
                "Nhịp độ thong thả: chỉ xếp 2 điểm tham quan chính mỗi ngày, dành nhiều thời gian tận hưởng và nghỉ ngơi.",
                List.of("nghỉ dưỡng", "cà phê", "hồ", "bãi biển"));
        add(m, "long_noon_rest", Group.HEALTH_PACE, "Cần nghỉ trưa dài",
                "Cần nghỉ trưa dài (12:00–14:00): buổi chiều chỉ bắt đầu tham quan từ sau 14:15.",
                List.of());

        // 3. Ăn uống
        add(m, "vegetarian", Group.DIET, "Ăn chay",
                "Ưu tiên nhà hàng/quán ăn chay thanh đạm hoặc có thực đơn chay phong phú.",
                List.of("chay", "thuần chay", "ấm thực chay"));
        add(m, "halal", Group.DIET, "Món Halal",
                "Tuân thủ chế độ ăn Halal (không thịt heo, ưu tiên nhà hàng Halal hoặc hải sản/chay phù hợp).",
                List.of("halal", "ấn độ", "chay"));
        add(m, "allergy_seafood", Group.DIET, "Dị ứng hải sản",
                "Khách dị ứng hải sản: TUYỆT ĐỐI không chọn quán chuyên hải sản, ốc, cua, ghẹ.",
                List.of("cơm niêu", "phở", "bún bò", "gà", "đặc sản"));
        add(m, "allergy_peanut", Group.DIET, "Dị ứng đậu phộng",
                "Lưu ý khách dị ứng đậu phộng/lạc khi gợi ý món ăn địa phương.",
                List.of());
        add(m, "no_spicy", Group.DIET, "Không ăn cay",
                "Khách không ăn cay: ưu tiên món thanh vị hoặc dặn nhà hàng chế biến không cay.",
                List.of("cơm", "phở", "hấp", "nướng"));
        add(m, "local_food", Group.DIET, "Ưu tiên món địa phương",
                "Ưu tiên thưởng thức đặc sản bản địa lâu đời, quán ăn truyền thống nổi tiếng của vùng.",
                List.of("đặc sản", "truyền thống", "gia truyền", "địa phương"));

        // 4. Sở thích
        add(m, "food_lover", Group.INTEREST, "Ẩm thực",
                "Tập trung khám phá ẩm thực, chợ truyền thống và các khu phố ẩm thực đặc sắc.",
                List.of("ẩm thực", "đặc sản", "chợ", "phố ẩm thực"));
        add(m, "culture_history", Group.INTEREST, "Văn hóa - lịch sử",
                "Ưu tiên di tích lịch sử, bảo tàng, kiến trúc cổ, làng nghề truyền thống.",
                List.of("di tích", "lịch sử", "bảo tàng", "phố cổ", "hoàng thành", "làng cổ"));
        add(m, "nature", Group.INTEREST, "Thiên nhiên",
                "Ưu tiên cảnh quan thiên nhiên xanh mát, hồ, rừng thông, vườn quốc gia, thác nước.",
                List.of("thiên nhiên", "rừng", "hồ", "thác", "vườn quốc gia", "sinh thái", "đồi"));
        add(m, "beach", Group.INTEREST, "Biển",
                "Ưu tiên bãi biển đẹp, đảo, vịnh biển và hoạt động ven biển.",
                List.of("bãi biển", "bãi tắm", "đảo", "vịnh", "bán đảo"));
        add(m, "photo_checkin", Group.INTEREST, "Check-in chụp ảnh",
                "Ưu tiên các điểm ngắm cảnh toàn cảnh, kiến trúc ấn tượng, góc chụp ảnh đẹp.",
                List.of("cầu", "quảng trường", "đồi", "làng bích họa", "phố cổ", "ngắm cảnh"));
        add(m, "shopping", Group.INTEREST, "Mua sắm",
                "Kết hợp ghé chợ địa phương, phố mua sắm đặc sản và quà lưu niệm.",
                List.of("chợ", "mua sắm", "trung tâm thương mại", "chợ đêm"));
        add(m, "spiritual", Group.INTEREST, "Tâm linh",
                "Ưu tiên tham quan chùa, đền, thiền viện, nhà thờ và không gian tâm linh thanh tịnh.",
                List.of("chùa", "đền", "thiền viện", "nhà thờ", "miếu", "thánh thất"));
        add(m, "nightlife", Group.INTEREST, "Cuộc sống về đêm",
                "Bổ sung trải nghiệm buổi tối sôi động như chợ đêm, phố đi bộ, ngắm cầu/thành phố lên đèn.",
                List.of("chợ đêm", "phố đi bộ", "phố đêm"));

        // 5. Ngân sách
        add(m, "budget_saving", Group.BUDGET, "Tiết kiệm",
                "Ngân sách tiết kiệm: ưu tiên điểm tham quan miễn phí hoặc vé vào cửa thấp, quán ăn bình dân ngon-rẻ.",
                List.of("công viên", "bãi biển", "quảng trường", "chợ", "phố cổ"));
        add(m, "budget_medium", Group.BUDGET, "Trung bình",
                "Ngân sách trung bình: cân đối hợp lý giữa các điểm có vé tham quan nổi bật và điểm miễn phí.",
                List.of());
        add(m, "budget_luxury", Group.BUDGET, "Cao cấp",
                "Ngân sách cao cấp: ưu tiên khu du lịch lớn, trải nghiệm chất lượng cao, nhà hàng sang trọng.",
                List.of("khu du lịch", "resort", "cáp treo", "du thuyền"));

        // 6. Di chuyển
        add(m, "motorbike", Group.TRANSPORT, "Xe máy",
                "Di chuyển bằng xe máy: linh hoạt các cung đường ngắm cảnh đẹp, bán kính vừa phải.",
                List.of("đèo", "hồ", "đồi", "bãi biển"));
        add(m, "car", Group.TRANSPORT, "Ô tô",
                "Di chuyển bằng ô tô riêng: chọn điểm có đường lớn và bãi đỗ ô tô thuận tiện.",
                List.of("khu du lịch", "bảo tàng", "quảng trường"));
        add(m, "taxi_ridehail", Group.TRANSPORT, "Taxi/xe công nghệ",
                "Di chuyển bằng taxi/xe công nghệ: gom các điểm theo cụm nội đô dễ gọi xe.",
                List.of());
        add(m, "public_transit", Group.TRANSPORT, "Phương tiện công cộng",
                "Di chuyển bằng phương tiện công cộng: ưu tiên các điểm trung tâm gần trục đường chính.",
                List.of("trung tâm", "bảo tàng", "công viên", "chợ"));

        // 7. Khác
        add(m, "avoid_crowds", Group.OTHER, "Tránh nơi đông đúc",
                "Tránh nơi quá đông đúc ồn ào: ưu tiên không gian yên tĩnh, thiên nhiên thoáng đãng hoặc khung giờ sớm.",
                List.of("thiền viện", "hồ", "làng cổ", "bảo tàng", "rừng"));
        add(m, "indoor_rain", Group.OTHER, "Ưu tiên hoạt động trong nhà khi trời mưa",
                "Dự phòng thời tiết mưa: ưu tiên bảo tàng, nhà trưng bày, dinh thự, chợ có mái che, không gian trong nhà.",
                List.of("bảo tàng", "dinh", "nhà trưng bày", "nhà thờ", "chợ", "trung tâm"));
        add(m, "nearby_cluster", Group.OTHER, "Ưu tiên chỗ gần nhau để giảm di chuyển",
                "Ưu tiên tối đa các địa điểm nằm gần nhau trong bán kính hẹp (< 8 km) mỗi buổi để giảm thời gian trên xe.",
                List.of());
        // Options of the AI form table (Phan_cong_code_AI 26/11, section 5) not covered by the codes above
        add(m, MOTION_SICK, Group.HEALTH_PACE, "Có người hay say xe",
                "Gom các điểm gần nhau, mỗi chặng di chuyển không quá 45 phút, tránh đường đèo dài trong ngày.",
                List.of());
        add(m, AVOID_NOON_SUN, Group.HEALTH_PACE, "Tránh nắng gắt 11:00 – 15:00",
                "Xếp điểm ngoài trời vào sáng sớm hoặc chiều muộn; khoảng 11:00 – 15:00 chọn điểm trong nhà.",
                List.of("bảo tàng", "trong nhà"));
        add(m, SUNRISE_SUNSET, Group.INTEREST, "Ngắm bình minh hoặc hoàng hôn",
                "Có một điểm ngắm bình minh (khoảng 05:30) hoặc hoàng hôn (khoảng 17:00) ở nơi ngắm cảnh đẹp.",
                List.of("ngắm hoàng hôn", "ngắm bình minh", "view"));
        add(m, LATE_NIGHT, Group.OTHER, "Đi chơi khuya",
                "Buổi tối được kéo dài tới khuya (muộn nhất 23:59) với các điểm còn mở cửa như chợ đêm, phố đi bộ.",
                List.of("chợ đêm", "phố đi bộ"));
        add(m, EXTRA_RESERVE, Group.BUDGET, "Chừa nhiều tiền dự phòng",
                "Giữ lại khoảng 25 % ngân sách làm dự phòng thay vì 15 %.",
                List.of());
        add(m, CHECKOUT, Group.OTHER, "Ngày cuối trả phòng 12:00",
                "Ngày cuối trả phòng trước 12:00; các điểm sau đó gần chỗ nghỉ để tiện lấy hành lý.",
                List.of());
        add(m, DRESS_CODE, Group.OTHER, "Nhắc trang phục ở chùa, đền",
                "Ghi chú mặc kín đáo ở các điểm tâm linh.",
                List.of());

        return Map.copyOf(m);
    }

    private static void add(
            Map<String, OptionItem> map,
            String code,
            Group group,
            String labelVi,
            String promptInstruction,
            List<String> ragBoostKeywords) {
        map.put(code, new OptionItem(code, group, labelVi, promptInstruction, List.copyOf(ragBoostKeywords)));
    }

    private static List<ConflictRule> buildConflictRules() {
        return List.of(
                new ConflictRule("budget_saving", "budget_luxury", ConflictSeverity.BLOCK,
                        "Mức ngân sách \"Tiết kiệm\" và \"Cao cấp\" mâu thuẫn nhau — vui lòng chỉ chọn một mức ngân sách."),
                new ConflictRule("budget_saving", "budget_medium", ConflictSeverity.BLOCK,
                        "Mức ngân sách \"Tiết kiệm\" và \"Trung bình\" không chọn đồng thời — vui lòng chọn một mức ngân sách."),
                new ConflictRule("budget_medium", "budget_luxury", ConflictSeverity.BLOCK,
                        "Mức ngân sách \"Trung bình\" và \"Cao cấp\" không chọn đồng thời — vui lòng chọn một mức ngân sách."),
                new ConflictRule("wheelchair", "motorbike", ConflictSeverity.BLOCK,
                        "\"Có người khuyết tật/xe lăn\" mâu thuẫn với phương tiện \"Xe máy\" — vui lòng chọn Ô tô hoặc Taxi/xe công nghệ."),
                new ConflictRule("elderly", "nightlife", ConflictSeverity.WARN,
                        "Lưu ý: Đoàn có người già nhưng chọn \"Cuộc sống về đêm\" — hệ thống sẽ chỉ gợi ý dạo phố nhẹ nhàng trước 21:00."),
                new ConflictRule("baby_stroller", "nightlife", ConflictSeverity.WARN,
                        "Lưu ý: Đoàn có em bé (xe đẩy) cùng \"Cuộc sống về đêm\" — nên hạn chế nơi ồn ào khuya muộn."),
                new ConflictRule("baby_stroller", "motorbike", ConflictSeverity.WARN,
                        "Lưu ý: Mang theo xe đẩy em bé khi đi \"Xe máy\" sẽ bất tiện, cân nhắc đổi sang Ô tô hoặc Taxi."),
                new ConflictRule("pregnant", "motorbike", ConflictSeverity.WARN,
                        "Lưu ý: Đoàn có người mang thai di chuyển bằng \"Xe máy\" nên giữ quãng đường ngắn và đường bằng phẳng.")
        );
    }
}
