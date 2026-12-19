package com.vietmate.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Loads curated training itineraries from {@code ai/data/drafts/train/*.json} (paired with scenario
 * metadata in {@code ai/data/scenarios_train.jsonl} and place coordinates in {@code database/places/places_import.json})
 * to power high-quality, realistic fallback schedules whenever the live LLM is unavailable or times out.
 *
 * <p>Selection priority:
 * <ol>
 *   <li><b>Tier 1 ({@code scenario_id >= 561})</b>: Real-world ground-truth tours (MIA.vn, Vietnam Airlines, etc.).</li>
 *   <li><b>Tier 2 ({@code scenario_id < 561})</b>: Approved curated itineraries ({@code 1.json .. 560.json}).</li>
 * </ol>
 */
public final class TrainDraftFallbackCatalog {

    private static final Logger log = LoggerFactory.getLogger(TrainDraftFallbackCatalog.class);

    /** Files from 561.json onwards are real-world ground-truth tours and always take top priority. */
    public static final int REAL_TOUR_MIN_ID = 561;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static volatile LoadedCatalog cachedCatalog;

    private TrainDraftFallbackCatalog() {
    }

    public record DraftEntry(
            int scenarioId,
            String model,
            String province,
            String pace,
            String normalizedSearchText,
            AiItineraryPlan plan
    ) {
        public boolean isRealWorldTour() {
            return scenarioId >= REAL_TOUR_MIN_ID;
        }
    }

    private record ScenarioMeta(int id, String province, int days, String pace, String interests, String request) {
    }

    private record LoadedCatalog(
            List<DraftEntry> realTours,
            List<DraftEntry> curatedDrafts,
            Map<String, CandidatePlace> bundledPlacesById
    ) {
    }

    /**
     * Looks up a realistic fallback itinerary from {@code ai/data/drafts/train}, strictly preferring
     * real-world tours ({@code >= 561.json}) over earlier drafts ({@code < 561.json}).
     */
    public static Optional<AiItineraryPlan> findBestPlan(
            String requestText,
            String destination,
            int expectedDays,
            long budgetVnd,
            String pace,
            List<CandidatePlace> runtimeCandidates,
            Set<String> excludePlaceIds) {

        if (!StringUtils.hasText(destination)) {
            return Optional.empty();
        }
        LoadedCatalog catalog = getCatalog();
        if (catalog.realTours().isEmpty() && catalog.curatedDrafts().isEmpty()) {
            return Optional.empty();
        }

        int targetDays = Math.max(1, expectedDays);
        Set<String> excluded = excludePlaceIds == null ? Set.of() : excludePlaceIds;
        String normDest = stripPlain(destination);
        String canonicalProv = canonicalProvinceFor(normDest);
        List<String> subRegionKws = subRegionKeywordsFor(normDest);
        Set<String> requestTokens = tokenizePlain(requestText);
        String normPace = AiModelClientSafePace(pace);

        // 1. Collect province-matching drafts in Tier 1 (>= 561) and Tier 2 (< 561)
        List<DraftEntry> tier1Prov = filterByProvince(catalog.realTours(), canonicalProv, normDest);
        List<DraftEntry> tier2Prov = filterByProvince(catalog.curatedDrafts(), canonicalProv, normDest);

        if (tier1Prov.isEmpty() && tier2Prov.isEmpty()) {
            return Optional.empty();
        }

        List<DraftEntry> tier1Sub = subRegionKws.isEmpty() ? tier1Prov : filterBySubRegion(tier1Prov, subRegionKws);
        List<DraftEntry> tier2Sub = subRegionKws.isEmpty() ? tier2Prov : filterBySubRegion(tier2Prov, subRegionKws);

        // Strict priority:
        // 1st: >= 561 matching sub-region (or province when no sub-region specified)
        // 2nd: < 561 matching sub-region (when user asked for a specific sub-region like Mũi Né not present in >= 561)
        // 3rd: >= 561 matching province broadly
        // 4th: < 561 matching province broadly
        List<DraftEntry> primaryPool;
        List<DraftEntry> secondaryPool;
        if (!tier1Sub.isEmpty()) {
            primaryPool = tier1Sub;
            secondaryPool = !tier2Sub.isEmpty() ? tier2Sub : combineLists(tier1Prov, tier2Prov);
        } else if (!tier2Sub.isEmpty()) {
            primaryPool = tier2Sub;
            secondaryPool = combineLists(tier1Prov, tier2Prov);
        } else if (!tier1Prov.isEmpty()) {
            primaryPool = tier1Prov;
            secondaryPool = tier2Prov;
        } else {
            primaryPool = tier2Prov;
            secondaryPool = List.of();
        }

        Map<String, CandidatePlace> placeLookup = new LinkedHashMap<>(catalog.bundledPlacesById());
        if (runtimeCandidates != null) {
            for (CandidatePlace cp : runtimeCandidates) {
                if (cp != null && StringUtils.hasText(cp.placeId())) {
                    placeLookup.putIfAbsent(cp.placeId(), cp);
                }
            }
        }

        // Special case: 1-day generation or single-day regeneration -> pick the best single day across primaryPool first
        if (targetDays == 1 && !excluded.isEmpty()) {
            Optional<AiItineraryPlan> singleDay = pickBestSingleDayPlan(
                    primaryPool, secondaryPool, destination, budgetVnd, normPace, requestTokens, excluded, placeLookup);
            if (singleDay.isPresent()) {
                return singleDay;
            }
        }

        List<DraftEntry> rankedPrimary = rankDrafts(primaryPool, targetDays, normPace, requestTokens, excluded);
        if (rankedPrimary.isEmpty()) {
            return Optional.empty();
        }

        DraftEntry winner = rankedPrimary.get(0);
        List<AiItineraryPlan.PlanDay> assembledDays = new ArrayList<>(targetDays);
        Set<String> usedSights = new HashSet<>(excluded);

        appendNonOverlappingDays(winner.plan().days(), assembledDays, targetDays, usedSights, placeLookup, true);

        // If the best real tour has fewer days than requested (e.g. 2-day real tour for a 3-day request),
        // stitch additional days from other Tier 1 (>= 561) tours first, then Tier 2 (< 561) tours!
        if (assembledDays.size() < targetDays) {
            for (int i = 1; i < rankedPrimary.size() && assembledDays.size() < targetDays; i++) {
                appendNonOverlappingDays(rankedPrimary.get(i).plan().days(),
                        assembledDays, targetDays, usedSights, placeLookup, false);
            }
        }
        if (assembledDays.size() < targetDays && !secondaryPool.isEmpty()) {
            List<DraftEntry> rankedSecondary = rankDrafts(secondaryPool, targetDays, normPace, requestTokens, usedSights);
            for (DraftEntry extra : rankedSecondary) {
                if (assembledDays.size() >= targetDays) {
                    break;
                }
                appendNonOverlappingDays(extra.plan().days(),
                        assembledDays, targetDays, usedSights, placeLookup, false);
            }
        }

        if (assembledDays.isEmpty()) {
            return Optional.empty();
        }

        AiItineraryPlan adapted = finalizePlan(
                winner, assembledDays, destination, targetDays, budgetVnd, placeLookup, runtimeCandidates);
        log.info("Selected train-draft fallback scenario #{} (tier={}, model='{}') for '{}' ({} day(s))",
                winner.scenarioId(),
                winner.isRealWorldTour() ? "REAL_561+" : "CURATED_<561",
                winner.model(),
                destination,
                adapted.days().size());
        return Optional.of(adapted);
    }

    /**
     * Looks up full place metadata from {@code database/places/places_import.json} by {@code place_id}.
     */
    public static Optional<CandidatePlace> findBundledPlace(String placeId) {
        if (!StringUtils.hasText(placeId)) {
            return Optional.empty();
        }
        return Optional.ofNullable(getCatalog().bundledPlacesById().get(placeId.trim()));
    }

    /**
     * Exposed for tests to verify catalog loading and priority tiers.
     */
    static List<DraftEntry> realTourEntries() {
        return getCatalog().realTours();
    }

    private static Optional<AiItineraryPlan> pickBestSingleDayPlan(
            List<DraftEntry> primaryPool,
            List<DraftEntry> secondaryPool,
            String destination,
            long budgetVnd,
            String normPace,
            Set<String> requestTokens,
            Set<String> excluded,
            Map<String, CandidatePlace> placeLookup) {

        record ScoredDay(DraftEntry entry, AiItineraryPlan.PlanDay day, int score) { }
        List<ScoredDay> candidates = new ArrayList<>();

        for (List<DraftEntry> pool : List.of(primaryPool, secondaryPool)) {
            candidates.clear();
            for (DraftEntry e : pool) {
                int base = scoreDraft(e, 1, normPace, requestTokens, excluded);
                for (AiItineraryPlan.PlanDay d : e.plan().days()) {
                    if (d.activities() == null || d.activities().isEmpty()) {
                        continue;
                    }
                    int overlapCount = 0;
                    for (AiItineraryPlan.PlanActivity a : d.activities()) {
                        if (a.placeId() != null && excluded.contains(a.placeId())) {
                            overlapCount++;
                        }
                    }
                    int dayScore = base - overlapCount * 45 + Math.min(20, d.activities().size() * 4);
                    candidates.add(new ScoredDay(e, d, dayScore));
                }
            }
            if (!candidates.isEmpty()) {
                candidates.sort(Comparator.comparingInt(ScoredDay::score).reversed()
                        .thenComparing(sd -> -sd.entry().scenarioId()));
                ScoredDay best = candidates.get(0);
                List<AiItineraryPlan.PlanDay> oneDay = List.of(
                        new AiItineraryPlan.PlanDay(1, best.day().theme(), best.day().activities()));
                return Optional.of(finalizePlan(best.entry(), oneDay, destination, 1, budgetVnd, placeLookup, null));
            }
        }
        return Optional.empty();
    }

    private static void appendNonOverlappingDays(
            List<AiItineraryPlan.PlanDay> sourceDays,
            List<AiItineraryPlan.PlanDay> outDays,
            int targetDays,
            Set<String> usedSights,
            Map<String, CandidatePlace> placeLookup,
            boolean allowFirstDraft) {

        if (sourceDays == null) {
            return;
        }
        for (AiItineraryPlan.PlanDay srcDay : sourceDays) {
            if (outDays.size() >= targetDays) {
                break;
            }
            List<AiItineraryPlan.PlanActivity> acts = srcDay.activities();
            if (acts == null || acts.isEmpty()) {
                continue;
            }
            List<AiItineraryPlan.PlanActivity> kept = new ArrayList<>(acts.size());
            int sightCount = 0;
            int novelSightCount = 0;
            for (AiItineraryPlan.PlanActivity a : acts) {
                CandidatePlace cp = a.placeId() != null ? placeLookup.get(a.placeId()) : null;
                boolean isFoodOrStay = cp != null && (cp.isRestaurant() || cp.isLodging())
                        || (a.placeId() != null && a.placeId().startsWith("VNT-REST-"));
                if (!isFoodOrStay) {
                    sightCount++;
                    if (a.placeId() != null && usedSights.contains(a.placeId())) {
                        continue;
                    }
                    novelSightCount++;
                }
                kept.add(a);
            }
            if (!allowFirstDraft && sightCount > 0 && novelSightCount == 0) {
                continue;
            }
            if (kept.isEmpty()) {
                continue;
            }
            for (AiItineraryPlan.PlanActivity a : kept) {
                CandidatePlace cp = a.placeId() != null ? placeLookup.get(a.placeId()) : null;
                boolean isFoodOrStay = cp != null && (cp.isRestaurant() || cp.isLodging())
                        || (a.placeId() != null && a.placeId().startsWith("VNT-REST-"));
                if (!isFoodOrStay && a.placeId() != null) {
                    usedSights.add(a.placeId());
                }
            }
            int nextDayNum = outDays.size() + 1;
            outDays.add(new AiItineraryPlan.PlanDay(nextDayNum, srcDay.theme(), kept));
        }
    }

    private static AiItineraryPlan finalizePlan(
            DraftEntry baseEntry,
            List<AiItineraryPlan.PlanDay> rawDays,
            String destination,
            int targetDays,
            long budgetVnd,
            Map<String, CandidatePlace> placeLookup,
            List<CandidatePlace> runtimeCandidates) {

        // Calculate raw total first so we can scale proportionally if rawTotal > budgetVnd
        long rawTotal = 0L;
        for (AiItineraryPlan.PlanDay d : rawDays) {
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                if (a.estimatedCost() != null && a.estimatedCost() > 0) {
                    rawTotal += a.estimatedCost();
                }
            }
        }
        double costScale = (budgetVnd > 0 && rawTotal > budgetVnd)
                ? Math.max(0.25, (budgetVnd * 0.88) / rawTotal)
                : 1.0;

        // If we are still short of targetDays (e.g. user requested 5 days while drafts had 3 days),
        // build remaining days cleanly from unused places in the same destination
        List<AiItineraryPlan.PlanDay> allDays = new ArrayList<>(rawDays);
        if (allDays.size() < targetDays) {
            Set<String> usedIds = new HashSet<>();
            for (AiItineraryPlan.PlanDay d : allDays) {
                for (AiItineraryPlan.PlanActivity a : d.activities()) {
                    if (a.placeId() != null) {
                        usedIds.add(a.placeId());
                    }
                }
            }
            List<CandidatePlace> extraPool = new ArrayList<>();
            if (runtimeCandidates != null) {
                for (CandidatePlace cp : runtimeCandidates) {
                    if (cp != null && cp.placeId() != null && !usedIds.contains(cp.placeId())) {
                        extraPool.add(cp);
                    }
                }
            }
            if (extraPool.size() < (targetDays - allDays.size()) * 3) {
                String canonProv = canonicalProvinceFor(stripPlain(destination));
                for (CandidatePlace cp : placeLookup.values()) {
                    if (cp.placeId() != null && !usedIds.contains(cp.placeId())
                            && stripPlain(cp.province()).equals(canonProv)) {
                        extraPool.add(cp);
                        if (extraPool.size() >= 30) {
                            break;
                        }
                    }
                }
            }
            if (!extraPool.isEmpty()) {
                int missing = targetDays - allDays.size();
                long remBudget = budgetVnd > 0 ? Math.max(400_000L * missing, budgetVnd / targetDays * missing) : missing * 1_200_000L;
                AiItineraryPlan filler = AiPromptBuilder.buildHeuristicCandidatePlan(
                        destination, missing, remBudget, baseEntry.pace(), extraPool);
                for (AiItineraryPlan.PlanDay fd : filler.days()) {
                    int dNum = allDays.size() + 1;
                    allDays.add(new AiItineraryPlan.PlanDay(
                            dNum,
                            "Ngày " + dNum + ": Khám phá thêm " + destination,
                            fd.activities()));
                }
            }
        }

        List<AiItineraryPlan.PlanDay> enrichedDays = new ArrayList<>(allDays.size());
        long finalTotal = 0L;
        for (int i = 0; i < allDays.size(); i++) {
            AiItineraryPlan.PlanDay d = allDays.get(i);
            int dayNum = i + 1;
            List<AiItineraryPlan.PlanActivity> enrichedActs = new ArrayList<>(d.activities().size());
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                CandidatePlace cp = a.placeId() != null ? placeLookup.get(a.placeId()) : null;
                long rawCost = a.estimatedCost() != null && a.estimatedCost() >= 0 ? a.estimatedCost() : 0L;
                long scaledCost = costScale < 1.0 && rawCost > 0
                        ? Math.max(10_000L, Math.round((rawCost * costScale) / 10_000.0) * 10_000L)
                        : rawCost;
                finalTotal += scaledCost;

                String sess = StringUtils.hasText(a.session()) ? a.session() : AiPromptBuilder.inferSession(a.startTime());
                enrichedActs.add(new AiItineraryPlan.PlanActivity(
                        sess,
                        a.startTime(),
                        a.endTime(),
                        cp != null ? cp.placeId() : a.placeId(),
                        cp != null ? cp.name() : a.placeName(),
                        scaledCost,
                        a.reason(),
                        cp != null ? cp.address() : a.address(),
                        cp != null ? cp.placeTypeCode() : a.placeType(),
                        cp != null ? cp.latitude() : a.latitude(),
                        cp != null ? cp.longitude() : a.longitude()
                ));
            }
            String theme = StringUtils.hasText(d.theme()) ? d.theme() : ("Ngày " + dayNum + ": Khám phá " + destination);
            enrichedDays.add(new AiItineraryPlan.PlanDay(dayNum, theme, enrichedActs));
        }

        String rawTitle = baseEntry.plan().title();
        String finalTitle;
        if (StringUtils.hasText(rawTitle) && stripPlain(rawTitle).contains(stripPlain(destination))
                && baseEntry.plan().days().size() == enrichedDays.size()) {
            finalTitle = rawTitle.trim();
        } else {
            finalTitle = "Khám phá " + destination.trim() + " " + enrichedDays.size() + " ngày"
                    + (enrichedDays.size() > 1 ? " " + (enrichedDays.size() - 1) + " đêm" : "");
        }

        String summary = StringUtils.hasText(baseEntry.plan().summary())
                ? baseEntry.plan().summary()
                : ("Lịch trình thực tế " + enrichedDays.size() + " ngày tại " + destination.trim() + ".");
        List<String> notes = baseEntry.plan().notes() != null && !baseEntry.plan().notes().isEmpty()
                ? baseEntry.plan().notes()
                : List.of("Lịch trình tham khảo từ dữ liệu hành trình thực tế của VietMate.");

        return new AiItineraryPlan(finalTitle, summary, enrichedDays, finalTotal, notes);
    }

    private static List<DraftEntry> rankDrafts(
            List<DraftEntry> pool,
            int targetDays,
            String normPace,
            Set<String> requestTokens,
            Set<String> excluded) {
        List<DraftEntry> copy = new ArrayList<>(pool);
        copy.sort(Comparator
                .comparingInt((DraftEntry e) -> scoreDraft(e, targetDays, normPace, requestTokens, excluded))
                .reversed()
                .thenComparing(Comparator.comparingInt(DraftEntry::scenarioId).reversed()));
        return copy;
    }

    private static int scoreDraft(
            DraftEntry e,
            int targetDays,
            String normPace,
            Set<String> requestTokens,
            Set<String> excluded) {
        int score = e.isRealWorldTour() ? 1000 : 0;
        int dCount = e.plan().days().size();
        if (dCount == targetDays) {
            score += 120;
        } else if (dCount > targetDays) {
            score += Math.max(20, 80 - (dCount - targetDays) * 15);
        } else {
            score += Math.max(10, 55 - (targetDays - dCount) * 15);
        }
        if (normPace.equalsIgnoreCase(e.pace())) {
            score += 20;
        }
        for (String tok : requestTokens) {
            if (tok.length() >= 3 && e.normalizedSearchText().contains(tok)) {
                score += 8;
            }
        }
        if (!excluded.isEmpty()) {
            int collisions = 0;
            for (AiItineraryPlan.PlanDay d : e.plan().days()) {
                for (AiItineraryPlan.PlanActivity a : d.activities()) {
                    if (a.placeId() != null && excluded.contains(a.placeId())) {
                        collisions++;
                    }
                }
            }
            score -= collisions * 25;
        }
        return score;
    }

    private static List<DraftEntry> filterByProvince(List<DraftEntry> source, String canonicalProv, String normDest) {
        List<DraftEntry> out = new ArrayList<>();
        for (DraftEntry e : source) {
            String ep = stripPlain(e.province());
            if ((!canonicalProv.isEmpty() && ep.equals(canonicalProv))
                    || (!normDest.isEmpty() && ep.contains(normDest))) {
                out.add(e);
            }
        }
        return out;
    }

    private static List<DraftEntry> filterBySubRegion(List<DraftEntry> source, List<String> subRegionKws) {
        List<DraftEntry> out = new ArrayList<>();
        for (DraftEntry e : source) {
            for (String kw : subRegionKws) {
                if (e.normalizedSearchText().contains(kw)) {
                    out.add(e);
                    break;
                }
            }
        }
        return out;
    }

    private static List<DraftEntry> combineLists(List<DraftEntry> a, List<DraftEntry> b) {
        List<DraftEntry> out = new ArrayList<>(a.size() + b.size());
        out.addAll(a);
        out.addAll(b);
        return out;
    }

    private static LoadedCatalog getCatalog() {
        LoadedCatalog local = cachedCatalog;
        if (local != null) {
            return local;
        }
        synchronized (TrainDraftFallbackCatalog.class) {
            if (cachedCatalog != null) {
                return cachedCatalog;
            }
            cachedCatalog = loadFromDisk();
            return cachedCatalog;
        }
    }

    private static LoadedCatalog loadFromDisk() {
        Map<String, CandidatePlace> placesById = loadBundledPlaces();
        Map<Integer, ScenarioMeta> scenarios = loadScenarios();
        List<DraftEntry> realTours = new ArrayList<>();
        List<DraftEntry> curatedDrafts = new ArrayList<>();

        Path draftsDir = resolveRelativePath(Path.of("ai", "data", "drafts", "train"));
        if (draftsDir != null && Files.isDirectory(draftsDir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(draftsDir, "*.json")) {
                for (Path file : stream) {
                    try {
                        JsonNode root = MAPPER.readTree(file.toFile());
                        if (root == null || !root.hasNonNull("itinerary")) {
                            continue;
                        }
                        int sid = root.hasNonNull("scenario_id")
                                ? root.get("scenario_id").asInt()
                                : parseFileId(file.getFileName().toString());
                        if (sid <= 0) {
                            continue;
                        }
                        AiItineraryPlan plan = MAPPER.treeToValue(root.get("itinerary"), AiItineraryPlan.class);
                        if (plan == null || plan.days() == null || plan.days().isEmpty()) {
                            continue;
                        }
                        ScenarioMeta meta = scenarios.get(sid);
                        String province = meta != null && StringUtils.hasText(meta.province())
                                ? meta.province().trim()
                                : inferProvinceFromPlaces(plan, placesById);
                        String pace = meta != null && StringUtils.hasText(meta.pace()) ? meta.pace() : "NORMAL";
                        String model = root.path("model").asText("");

                        StringBuilder searchSb = new StringBuilder();
                        searchSb.append(province).append(' ');
                        if (plan.title() != null) {
                            searchSb.append(plan.title()).append(' ');
                        }
                        if (plan.summary() != null) {
                            searchSb.append(plan.summary()).append(' ');
                        }
                        if (meta != null) {
                            if (meta.interests() != null) {
                                searchSb.append(meta.interests()).append(' ');
                            }
                            if (meta.request() != null) {
                                searchSb.append(meta.request()).append(' ');
                            }
                        }
                        for (AiItineraryPlan.PlanDay d : plan.days()) {
                            if (d.theme() != null) {
                                searchSb.append(d.theme()).append(' ');
                            }
                            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                                if (a.placeName() != null) {
                                    searchSb.append(a.placeName()).append(' ');
                                }
                                CandidatePlace cp = a.placeId() != null ? placesById.get(a.placeId()) : null;
                                if (cp != null && cp.address() != null) {
                                    searchSb.append(cp.address()).append(' ');
                                }
                            }
                        }

                        DraftEntry entry = new DraftEntry(
                                sid, model, province, pace, stripPlain(searchSb.toString()), plan);
                        if (sid >= REAL_TOUR_MIN_ID) {
                            realTours.add(entry);
                        } else {
                            curatedDrafts.add(entry);
                        }
                    } catch (Exception ex) {
                        log.debug("Skipped malformed train-draft {}: {}", file.getFileName(), ex.getMessage());
                    }
                }
            } catch (Exception e) {
                log.warn("Could not scan ai/data/drafts/train: {}", e.getMessage());
            }
        }

        realTours.sort(Comparator.comparingInt(DraftEntry::scenarioId));
        curatedDrafts.sort(Comparator.comparingInt(DraftEntry::scenarioId));
        log.info("Loaded train-draft fallback catalog: {} real-world tours (>=561) + {} curated drafts (<561)",
                realTours.size(), curatedDrafts.size());
        return new LoadedCatalog(List.copyOf(realTours), List.copyOf(curatedDrafts), placesById);
    }

    private static Map<Integer, ScenarioMeta> loadScenarios() {
        Map<Integer, ScenarioMeta> map = new HashMap<>();
        for (String rel : List.of("scenarios_train.jsonl", "scenarios_test.jsonl")) {
            Path p = resolveRelativePath(Path.of("ai", "data", rel));
            if (p == null || !Files.exists(p)) {
                continue;
            }
            try (BufferedReader br = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    try {
                        JsonNode n = MAPPER.readTree(trimmed);
                        int id = n.path("id").asInt(-1);
                        if (id <= 0) {
                            continue;
                        }
                        String prov = n.path("province").asText("");
                        int days = n.path("days").asInt(1);
                        String pace = n.path("pace").asText("NORMAL");
                        String interests = n.has("interests") ? n.get("interests").toString() : "";
                        String req = n.path("request").asText("");
                        map.put(id, new ScenarioMeta(id, prov, days, pace, interests, req));
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return map;
    }

    private static Map<String, CandidatePlace> loadBundledPlaces() {
        Map<String, CandidatePlace> map = new LinkedHashMap<>();
        Path p = resolveRelativePath(Path.of("database", "places", "places_import.json"));
        if (p == null || !Files.exists(p)) {
            return map;
        }
        try {
            JsonNode root = MAPPER.readTree(p.toFile());
            if (root == null || !root.isArray()) {
                return map;
            }
            for (JsonNode n : root) {
                String placeId = n.path("google_place_id").asText(null);
                String name = n.path("name").asText(null);
                if (!StringUtils.hasText(placeId) || !StringUtils.hasText(name)) {
                    continue;
                }
                String placeType = n.path("place_type").asText("ATTRACTION");
                String province = n.path("province").asText("");
                String address = n.path("address").asText(province);
                String desc = n.path("summary").asText(null);
                String openTime = n.path("open_time").asText(null);
                String closeTime = n.path("close_time").asText(null);
                String openHours = (StringUtils.hasText(openTime) && StringUtils.hasText(closeTime))
                        ? openTime + "-" + closeTime
                        : null;
                Double lat = n.hasNonNull("latitude") ? n.get("latitude").asDouble() : null;
                Double lng = n.hasNonNull("longitude") ? n.get("longitude").asDouble() : null;
                BigDecimal ticket = n.hasNonNull("ticket_price")
                        ? BigDecimal.valueOf(n.get("ticket_price").asLong())
                        : BigDecimal.ZERO;
                BigDecimal rating = n.hasNonNull("rating")
                        ? BigDecimal.valueOf(n.get("rating").asDouble()).setScale(1, RoundingMode.HALF_UP)
                        : new BigDecimal("4.5");
                map.put(placeId, new CandidatePlace(
                        placeId, name, CandidatePlace.toTypeLabel(placeType), placeType,
                        province, address, desc, openHours, lat, lng, ticket, rating));
            }
        } catch (Exception e) {
            log.debug("Could not load places_import.json for train-draft catalog: {}", e.getMessage());
        }
        return map;
    }

    private static Path resolveRelativePath(Path rel) {
        if (Files.exists(rel)) {
            return rel;
        }
        Path parent = Path.of("..").resolve(rel);
        if (Files.exists(parent)) {
            return parent;
        }
        return null;
    }

    private static int parseFileId(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        try {
            return Integer.parseInt(stem.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String inferProvinceFromPlaces(AiItineraryPlan plan, Map<String, CandidatePlace> placesById) {
        for (AiItineraryPlan.PlanDay d : plan.days()) {
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                CandidatePlace cp = a.placeId() != null ? placesById.get(a.placeId()) : null;
                if (cp != null && StringUtils.hasText(cp.province())) {
                    return cp.province();
                }
            }
        }
        return "";
    }

    private static String canonicalProvinceFor(String normDest) {
        if (normDest.isEmpty()) {
            return "";
        }
        if (normDest.contains("da lat") || normDest.contains("lam dong")
                || normDest.contains("mui ne") || normDest.contains("phan thiet")
                || normDest.contains("binh thuan") || normDest.contains("dak nong") || normDest.contains("bao loc")) {
            return "lam dong";
        }
        if (normDest.contains("da nang") || normDest.contains("hoi an") || normDest.contains("quang nam")) {
            return "da nang";
        }
        if (normDest.contains("nha trang") || normDest.contains("khanh hoa") || normDest.contains("cam ranh")
                || normDest.contains("ninh thuan") || normDest.contains("phan rang") || normDest.contains("vinh hy")) {
            return "khanh hoa";
        }
        if (normDest.contains("ha giang") || normDest.contains("dong van") || normDest.contains("meo vac")
                || normDest.contains("quan ba") || normDest.contains("tuyen quang")) {
            return "tuyen quang";
        }
        if (normDest.contains("sa pa") || normDest.contains("sapa") || normDest.contains("lao cai")
                || normDest.contains("yen bai") || normDest.contains("mu cang chai")) {
            return "lao cai";
        }
        if (normDest.contains("phu quoc") || normDest.contains("kien giang") || normDest.contains("an giang")
                || normDest.contains("chau doc") || normDest.contains("ha tien")) {
            return "an giang";
        }
        if (normDest.contains("ha long") || normDest.contains("quang ninh") || normDest.contains("co to")
                || normDest.contains("van don") || normDest.contains("yen tu")) {
            return "quang ninh";
        }
        if (normDest.contains("cat ba") || normDest.contains("hai phong") || normDest.contains("hai duong")) {
            return "hai phong";
        }
        if (normDest.contains("mai chau") || normDest.contains("hoa binh") || normDest.contains("tam dao")
                || normDest.contains("vinh phuc") || normDest.contains("phu tho")) {
            return "phu tho";
        }
        if (normDest.contains("phu yen") || normDest.contains("tuy hoa") || normDest.contains("dak lak")
                || normDest.contains("buon ma thuot")) {
            return "dak lak";
        }
        if (normDest.contains("phong nha") || normDest.contains("quang binh") || normDest.contains("dong hoi")
                || normDest.contains("quang tri")) {
            return "quang tri";
        }
        if (normDest.contains("ly son") || normDest.contains("mang den") || normDest.contains("kon tum")
                || normDest.contains("quang ngai")) {
            return "quang ngai";
        }
        if (normDest.contains("hue") || normDest.contains("thua thien")) {
            return "hue";
        }
        if (normDest.contains("ha noi")) {
            return "ha noi";
        }
        if (normDest.contains("ninh binh") || normDest.contains("trang an") || normDest.contains("tam coc")
                || normDest.contains("ha nam") || normDest.contains("nam dinh")) {
            return "ninh binh";
        }
        if (normDest.contains("can tho") || normDest.contains("soc trang") || normDest.contains("hau giang")) {
            return "can tho";
        }
        if (normDest.contains("ben tre") || normDest.contains("tra vinh") || normDest.contains("vinh long")) {
            return "vinh long";
        }
        if (normDest.contains("ca mau") || normDest.contains("bac lieu")) {
            return "ca mau";
        }
        if (normDest.contains("bac giang") || normDest.contains("bac ninh")) {
            return "bac ninh";
        }
        if (normDest.contains("thai binh") || normDest.contains("hung yen")) {
            return "hung yen";
        }
        if (normDest.contains("bac kan") || normDest.contains("thai nguyen")) {
            return "thai nguyen";
        }
        if (normDest.contains("long an") || normDest.contains("tay ninh")) {
            return "tay ninh";
        }
        if (normDest.contains("binh phuoc") || normDest.contains("dong nai")) {
            return "dong nai";
        }
        if (normDest.contains("tien giang") || normDest.contains("dong thap")) {
            return "dong thap";
        }
        return normDest;
    }

    private static List<String> subRegionKeywordsFor(String normDest) {
        if (normDest.contains("da lat")) {
            return List.of("da lat", "xuan huong", "tuyen lam", "langbiang", "lam vien", "cau dat");
        }
        if (normDest.contains("mui ne") || normDest.contains("phan thiet") || normDest.contains("binh thuan")) {
            return List.of("mui ne", "phan thiet", "binh thuan", "bau trang", "hon rom");
        }
        if (normDest.contains("hoi an")) {
            return List.of("hoi an", "bay mau", "my son", "cu lao cham");
        }
        if (normDest.contains("da nang")) {
            return List.of("da nang", "son tra", "ngu hanh son", "hai chau", "my khe", "ba na");
        }
        if (normDest.contains("nha trang")) {
            return List.of("nha trang", "ponagar", "vinwonders", "hon mun", "hon tam", "dam");
        }
        if (normDest.contains("ninh thuan") || normDest.contains("phan rang") || normDest.contains("vinh hy")) {
            return List.of("ninh thuan", "phan rang", "vinh hy", "hang rai");
        }
        if (normDest.contains("ha giang") || normDest.contains("dong van") || normDest.contains("meo vac")) {
            return List.of("ha giang", "dong van", "meo vac", "quan ba", "lung cu", "ma pi leng", "hoang su phi");
        }
        if (normDest.contains("sa pa") || normDest.contains("sapa")) {
            return List.of("sa pa", "sapa", "fansipan", "cat cat", "ta van", "o quy ho");
        }
        if (normDest.contains("phu quoc")) {
            return List.of("phu quoc", "duong dong", "an thoi", "ham ninh", "hon thom", "bai sao");
        }
        if (normDest.contains("ha long")) {
            return List.of("ha long", "tuan chau", "bai chay", "sung sot", "titop");
        }
        if (normDest.contains("cat ba")) {
            return List.of("cat ba", "lan ha");
        }
        if (normDest.contains("mai chau") || normDest.contains("hoa binh")) {
            return List.of("mai chau", "hoa binh", "ban lac", "da bia");
        }
        if (normDest.contains("tam dao")) {
            return List.of("tam dao", "tay thien", "vinh phuc");
        }
        if (normDest.contains("phu yen") || normDest.contains("tuy hoa")) {
            return List.of("phu yen", "tuy hoa", "ganh da dia", "bai xep", "mui dien");
        }
        if (normDest.contains("phong nha") || normDest.contains("quang binh") || normDest.contains("dong hoi")) {
            return List.of("phong nha", "quang binh", "dong hoi", "thien duong", "nhat le");
        }
        if (normDest.contains("ly son")) {
            return List.of("ly son");
        }
        if (normDest.contains("mang den")) {
            return List.of("mang den", "kon tum");
        }
        return List.of();
    }

    private static String AiModelClientSafePace(String pace) {
        if (!StringUtils.hasText(pace)) {
            return "NORMAL";
        }
        String u = pace.trim().toUpperCase(Locale.ROOT);
        if ("RELAXED".equals(u)) {
            return "RELAXED";
        }
        if ("PACKED".equals(u) || "ADVENTUROUS".equals(u)) {
            return "PACKED";
        }
        return "NORMAL";
    }

    static String stripPlain(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static Set<String> tokenizePlain(String text) {
        if (!StringUtils.hasText(text)) {
            return Set.of();
        }
        String[] parts = stripPlain(text).split("[^a-z0-9]+");
        Set<String> out = new HashSet<>();
        for (String p : parts) {
            if (p.length() >= 3) {
                out.add(p);
            }
        }
        return out;
    }
}
