package com.vietmate.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.place.client.PlaceSearchClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Builds the ~20 candidate places for AI itinerary generation, partial regeneration and fix suggestions
 * by combining Qdrant semantic search ({@link PlaceEmbeddingService}), the team place database in MySQL
 * ({@code places.source = 'PLACE_DB'}), and live Places API search ({@link PlaceSearchClient}, API-02)
 * (GBR-04, UC041, UC042, UC044).
 */
@Service
public class PlaceCandidateService {

    private static final Logger log = LoggerFactory.getLogger(PlaceCandidateService.class);

    public static final int DEFAULT_CANDIDATE_COUNT = 26;
    public static final int DEFAULT_RESTAURANT_QUOTA = 3;

    private final PlaceEmbeddingService embeddingService;
    private final PlaceSearchClient placeSearchClient;
    private final JdbcTemplate jdbc;
    private volatile List<CandidatePlace> bundledPlacesCache;
    private volatile VietnameseBm25Index bundledBm25Cache;

    /** Requirement 2.8: Bounded LRU + TTL cache for RAG candidate retrieval to minimize latency on repeated queries. */
    private static final int RAG_CACHE_MAX_SIZE = 256;
    private static final long RAG_CACHE_TTL_MS = 30 * 60 * 1000L;
    private record CachedCandidates(List<CandidatePlace> candidates, long expiresAtMs) { }
    private final Map<String, CachedCandidates> ragCache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedCandidates> eldest) {
                    return size() > RAG_CACHE_MAX_SIZE;
                }
            });
    private final AtomicLong ragCacheHits = new AtomicLong();
    private final AtomicLong ragCacheMisses = new AtomicLong();

    public PlaceCandidateService(
            PlaceEmbeddingService embeddingService,
            PlaceSearchClient placeSearchClient,
            JdbcTemplate jdbc) {
        this.embeddingService = embeddingService;
        this.placeSearchClient = placeSearchClient;
        this.jdbc = jdbc;
    }

    /**
     * DEF-95: refuses a destination the system has no place for. Without this check "Paris" (or a typing mistake)
     * matched nothing, the province filter fell away and the plan mixed places from all over the country.
     */
    public void requireKnownDestination(String destination) {
        if (!isKnownDestination(destination)) {
            throw new AiRuleException("VietMate chưa có dữ liệu về điểm đến \"" + (destination == null ? "" : destination.trim())
                    + "\". Hãy nhập tên tỉnh, thành phố hoặc điểm du lịch ở Việt Nam, ví dụ Đà Lạt, Hà Nội, Phú Quốc. "
                    + "Xu AI của bạn chưa bị trừ.");
        }
    }

    boolean isKnownDestination(String destination) {
        if (!StringUtils.hasText(destination)) {
            return false;
        }
        if (com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination) != null) {
            return true;
        }
        for (String part : destination.split("[,–—/&+]|\\s-\\s")) {
            String d = areaName(part);
            if (d.length() < 3 || d.equals("viet nam")) {
                continue;
            }
            if (loadBundledPlaces().isEmpty()) {
                // deployed without the bundled file: ask the places table (its collation ignores the marks)
                try {
                    String like = "%" + part.trim() + "%";
                    for (Map<String, Object> row : jdbc.queryForList(
                            "SELECT DISTINCT province, address FROM places WHERE province LIKE ? OR address LIKE ?", like, like)) {
                        if (isPartOfAddress(d, (String) row.get("province"), (String) row.get("address"))) {
                            return true;
                        }
                    }
                } catch (RuntimeException e) {
                    return true;   // cannot tell: do not block the user
                }
            }
            for (CandidatePlace cp : loadBundledPlaces()) {
                if (isPartOfAddress(d, cp.province(), cp.address())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A whole part of the address must match: "Paris" is not "02 Công xã Paris, phường Sài Gòn". */
    private static boolean isPartOfAddress(String area, String province, String address) {
        if (area.equals(areaName(province))) {
            return true;
        }
        if (address != null) {
            for (String piece : address.split(",")) {
                if (area.equals(areaName(piece))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** "Huyện Mộc Châu" gives "moc chau". */
    private static String areaName(String s) {
        return stripPlain(s).replaceFirst("^(thanh pho|tp\\.?|tinh|huyen|quan|thi xa|thi tran|xa|phuong|dac khu|dao) ", "").trim();
    }

    public long ragCacheHits() {
        return ragCacheHits.get();
    }

    public long ragCacheMisses() {
        return ragCacheMisses.get();
    }

    public void clearRagCache() {
        ragCache.clear();
    }

    /**
     * Backward-compatible entry point: retrieves up to {@code totalCount} (default 20) candidate places.
     */
    public List<CandidatePlace> retrieveCandidates(
            String destination,
            String interestsOrQuery,
            Set<String> excludePlaceIds,
            int totalCount,
            long shuffleSeed) {
        return retrieveCandidates(
                destination, 3, interestsOrQuery, List.of(), null, excludePlaceIds, totalCount, shuffleSeed);
    }

    /**
     * Retrieves up to {@code totalCount} candidate places using the upgraded 9-step RAG pipeline:
     * Query Rewriting -> Metadata Pre-filtering -> Hybrid (Qdrant Vector + Okapi BM25) ->
     * Deduplication + Diversity & Geographic Proximity Reranking -> LRU+TTL Cache.
     */
    public List<CandidatePlace> retrieveCandidates(
            String destination,
            int days,
            String interests,
            Collection<String> specialRequestCodes,
            String extraPrompt,
            Set<String> excludePlaceIds,
            int totalCount,
            long shuffleSeed) {
        return retrieveCandidatesWithAnchor(
                destination, days, interests, specialRequestCodes, extraPrompt,
                null, null, excludePlaceIds, totalCount);
    }

    public List<CandidatePlace> retrieveCandidatesWithAnchor(
            String destination,
            int days,
            String interests,
            Collection<String> specialRequestCodes,
            String extraPrompt,
            LatLng departureOrHotelAnchor,
            Double explicitRadiusKm,
            Set<String> excludePlaceIds,
            int totalCount) {

        int k = totalCount <= 0 ? DEFAULT_CANDIDATE_COUNT : totalCount;
        int restaurantTarget = Math.min(DEFAULT_RESTAURANT_QUOTA, Math.max(2, k / 4));
        int sightTarget = k - restaurantTarget;
        Set<String> excluded = mergeExcludedWithClosed(excludePlaceIds);
        boolean allowCafe = mentionsCafe(interests, extraPrompt);

        // Requirement 2.6: Clean structured query rewriting
        RagQueryRewriter.RewrittenRagQuery rewritten = RagQueryRewriter.rewrite(
                destination, days, interests, specialRequestCodes, extraPrompt);
        List<String> validCodes = rewritten.specialRequestCodes();

        String cacheKey = buildCacheKey(destination, rewritten, departureOrHotelAnchor, explicitRadiusKm, excluded, k);
        long now = System.currentTimeMillis();
        CachedCandidates hitCache = ragCache.get(cacheKey);
        if (hitCache != null && hitCache.expiresAtMs() > now) {
            ragCacheHits.incrementAndGet();
            return hitCache.candidates();
        }
        ragCacheMisses.incrementAndGet();

        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination);
        LatLng effectiveAnchor = departureOrHotelAnchor != null ? departureOrHotelAnchor : destCenter;
        double maxRadiusKm = explicitRadiusKm != null && explicitRadiusKm > 0
                ? explicitRadiusKm
                : rewritten.maxRadiusKm();

        Set<String> allowedProvinceTokens = allowedProvinceTokens(destination);
        List<String> subRegionKeywords = subRegionKeywordsFor(destination);

        // Pool of unique candidates by canonical key +vector rank/score tracking
        Map<String, CandidatePlace> candidatePool = new LinkedHashMap<>();
        Map<String, Double> vectorScoreByKey = new HashMap<>();
        Map<String, Integer> vectorRankByKey = new HashMap<>();
        Set<String> seenCanonicalKeys = new HashSet<>();

        // 1. Qdrant vector search (sight + meal queries run in parallel)
        boolean hasVectorResults = false;
        try {
            var sightFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> embeddingService.search(rewritten.sightQuery(), destination, k * 2));
            var foodFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> embeddingService.search(rewritten.mealQuery(), destination, restaurantTarget * 3));

            List<PlaceSearchResult> semanticSights = sightFuture.join();
            List<PlaceSearchResult> semanticFoods = foodFuture.join();
            if (semanticSights == null) {
                semanticSights = List.of();
            }
            if (semanticFoods == null) {
                semanticFoods = List.of();
            }

            List<Long> allHitIds = new ArrayList<>(semanticSights.size() + semanticFoods.size());
            semanticSights.forEach(h -> allHitIds.add(h.placeId()));
            semanticFoods.forEach(h -> allHitIds.add(h.placeId()));
            Map<Long, DbPlaceMeta> metaById = loadDbMetaByIds(allHitIds);

            int rank = 0;
            for (PlaceSearchResult hit : semanticSights) {
                rank++;
                CandidatePlace cp = fromSearchResult(hit, metaById.get(hit.placeId()));
                if (tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                        allowedProvinceTokens, subRegionKeywords, destCenter, effectiveAnchor, maxRadiusKm, validCodes)) {
                    String cKey = canonicalKeyOf(cp);
                    vectorScoreByKey.put(cKey, Math.max(0.0, Math.min(1.0, hit.score())));
                    vectorRankByKey.put(cKey, rank);
                    hasVectorResults = true;
                }
            }
            int foodRank = 0;
            for (PlaceSearchResult hit : semanticFoods) {
                foodRank++;
                CandidatePlace cp = fromSearchResult(hit, metaById.get(hit.placeId()));
                if (tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                        allowedProvinceTokens, subRegionKeywords, destCenter, effectiveAnchor, maxRadiusKm, validCodes)) {
                    String cKey = canonicalKeyOf(cp);
                    vectorScoreByKey.putIfAbsent(cKey, Math.max(0.0, Math.min(1.0, hit.score())));
                    vectorRankByKey.putIfAbsent(cKey, foodRank);
                    hasVectorResults = true;
                }
            }
        } catch (Exception e) {
            log.warn("Qdrant candidate search for '{}' failed ({}); falling back to Hybrid BM25 + MySQL + Places API",
                    destination, e.getMessage());
        }

        // 2. Hybrid BM25 over MySQL + bundled places_import.json (Requirement 2.2 & 2.3: Metadata Pre-filter + BM25)
        // Always include top BM25 lexical matches so exact Vietnamese proper nouns & dietary tags are never missed!
        long curSights = candidatePool.values().stream().filter(c -> !c.isRestaurant() && !c.isLodging()).count();
        long curFoods = candidatePool.values().stream().filter(CandidatePlace::isRestaurant).count();
        boolean needsDbOrLexical = !hasVectorResults
                || curSights < sightTarget
                || curFoods < restaurantTarget
                || !validCodes.isEmpty()
                || StringUtils.hasText(interests)
                || StringUtils.hasText(extraPrompt);

        if (needsDbOrLexical) {
            List<CandidatePlace> dbCandidates = queryDatabaseOnlyCandidates(destination, rewritten.sightQuery());
            for (CandidatePlace cp : dbCandidates) {
                tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                        allowedProvinceTokens, subRegionKeywords, destCenter, effectiveAnchor, maxRadiusKm, validCodes);
            }
            long dbSights = candidatePool.values().stream().filter(c -> !c.isRestaurant() && !c.isLodging()).count();
            long dbFoods = candidatePool.values().stream().filter(CandidatePlace::isRestaurant).count();
            if (dbSights < sightTarget || dbFoods < restaurantTarget || !validCodes.isEmpty()) {
                for (CandidatePlace cp : queryBundledBm25PreFiltered(
                        destination, rewritten, allowedProvinceTokens, subRegionKeywords, destCenter,
                        effectiveAnchor, maxRadiusKm, validCodes, k * 2)) {
                    tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                            allowedProvinceTokens, subRegionKeywords, destCenter, effectiveAnchor, maxRadiusKm, validCodes);
                }
            }
        }

        // 3. Relax radius/strict pre-filter slightly if candidate pool is still sparse (< 6 sights)
        long afterLexSights = candidatePool.values().stream().filter(c -> !c.isRestaurant() && !c.isLodging()).count();
        if (afterLexSights < Math.min(6, sightTarget)) {
            for (CandidatePlace cp : queryBundledBm25PreFiltered(
                    destination, rewritten, allowedProvinceTokens, subRegionKeywords, destCenter,
                    null, 110.0, validCodes, k * 2)) {
                tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                        allowedProvinceTokens, subRegionKeywords, destCenter, null, 110.0, List.of());
            }
        }

        // 4. Live Places API (API-02) enrichment only when curated DB/Qdrant/bundled places are genuinely sparse
        try {
            long sightsNow = candidatePool.values().stream().filter(c -> !c.isRestaurant() && !c.isLodging()).count();
            long foodsNow = candidatePool.values().stream().filter(CandidatePlace::isRestaurant).count();
            Double biasLat = effectiveAnchor != null ? effectiveAnchor.latitude() : null;
            Double biasLng = effectiveAnchor != null ? effectiveAnchor.longitude() : null;
            if (sightsNow < Math.min(6, sightTarget)) {
                String apiSightQuery = "điểm tham quan du lịch " + destination;
                List<PlaceSummary> apiSights = placeSearchClient.search(
                        new PlaceSearchForm(truncateQuery(apiSightQuery), "tourist_attraction", null, null, biasLat, biasLng));
                if (apiSights != null) {
                    for (PlaceSummary ps : apiSights) {
                        CandidatePlace cp = fromPlaceSummary(ps, destination, "ATTRACTION");
                        tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                                allowedProvinceTokens, List.of(), destCenter, effectiveAnchor, 110.0, validCodes);
                    }
                }
            }
            if (foodsNow < Math.min(3, restaurantTarget)) {
                List<PlaceSummary> apiFoods = placeSearchClient.search(
                        new PlaceSearchForm(truncateQuery("nhà hàng đặc sản " + destination), "restaurant", null, null, biasLat, biasLng));
                if (apiFoods != null) {
                    for (PlaceSummary ps : apiFoods) {
                        CandidatePlace cp = fromPlaceSummary(ps, destination, "RESTAURANT");
                        tryRegisterCandidate(cp, excluded, seenCanonicalKeys, candidatePool,
                                allowedProvinceTokens, List.of(), destCenter, effectiveAnchor, 110.0, validCodes);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Places API (API-02) enrichment skipped or failed for '{}': {}", destination, e.getMessage());
        }

        // 5. Requirement 2.3 & 2.7 & Tasks 4-5: Hybrid BM25 + Vector Fusion + Coordinate Priority + Area Corridor Grouping + Cafe Cap
        List<CandidatePlace> finalRanked = rerankAndDiversifyPool(
                new ArrayList<>(candidatePool.values()),
                rewritten,
                vectorScoreByKey,
                vectorRankByKey,
                hasVectorResults,
                effectiveAnchor,
                validCodes,
                Math.max(1, days),
                allowCafe,
                sightTarget,
                restaurantTarget,
                k);

        List<CandidatePlace> immutableResult = List.copyOf(finalRanked);
        ragCache.put(cacheKey, new CachedCandidates(immutableResult, now + RAG_CACHE_TTL_MS));
        return immutableResult;
    }

    /**
     * Finds nearby alternative places of the same type for UC044 (GBR-19: 3-5 nearby places of the same type).
     */
    public List<CandidatePlace> findNearbyAlternatives(
            String destination,
            String currentPlaceName,
            String placeTypeCode,
            LatLng near,
            Set<String> excludePlaceIds,
            int limit) {

        int max = limit <= 0 ? 8 : limit;
        Set<String> excluded = mergeExcludedWithClosed(excludePlaceIds);
        Set<String> seenNames = new HashSet<>();
        if (StringUtils.hasText(currentPlaceName)) {
            seenNames.add(normName(currentPlaceName));
        }

        boolean wantsRestaurant = "RESTAURANT".equalsIgnoreCase(placeTypeCode) || "FOOD".equalsIgnoreCase(placeTypeCode);
        String apiType = wantsRestaurant ? "restaurant" : "tourist_attraction";
        String typeQuery = wantsRestaurant
                ? "nhà hàng quán ăn đặc sản " + destination
                : CandidatePlace.toTypeLabel(placeTypeCode) + " " + destination;

        List<CandidatePlace> pool = new ArrayList<>();

        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination);
        if (near != null && destCenter != null && near.haversineKm(destCenter) > 110.0) {
            near = destCenter;
        }
        Set<String> allowedProv = allowedProvinceTokens(destination);

        // 1. Live Places API (API-02) with proximity bias around `near`
        try {
            Double lat = near != null ? near.latitude() : (destCenter != null ? destCenter.latitude() : null);
            Double lng = near != null ? near.longitude() : (destCenter != null ? destCenter.longitude() : null);
            List<PlaceSummary> apiHits = new ArrayList<>();
            if (wantsRestaurant && outOfTown(near, destCenter)) {
                apiHits.addAll(placeSearchClient.search(new PlaceSearchForm("nhà hàng", apiType, null, null, lat, lng)));
            }
            if (apiHits.size() < 3) {
                apiHits.addAll(placeSearchClient.search(
                        new PlaceSearchForm(truncateQuery(typeQuery), apiType, null, null, lat, lng)));
            }
            for (PlaceSummary ps : apiHits) {
                if (ps == null || isClosedStatus(ps.businessStatus())) {
                    continue;
                }
                CandidatePlace cp = fromPlaceSummary(ps, destination, wantsRestaurant ? "RESTAURANT" : "ATTRACTION");
                if (cp != null && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !isExcluded(cp, excluded, seenNames)
                        && isValidTourismCandidate(cp, allowedProv, List.of(), destCenter)) {
                    pool.add(cp);
                    seenNames.add(normName(cp.name()));
                }
            }
        } catch (Exception e) {
            log.debug("Places API nearby search failed for '{}': {}", destination, e.getMessage());
        }

        // 2. Qdrant semantic search
        try {
            List<PlaceSearchResult> qdrantHits = embeddingService.search(typeQuery, destination, max * 2);
            Map<Long, DbPlaceMeta> metaById = loadDbMetaByIds(
                    qdrantHits.stream().map(PlaceSearchResult::placeId).toList());
            for (PlaceSearchResult hit : qdrantHits) {
                CandidatePlace cp = fromSearchResult(hit, metaById.get(hit.placeId()));
                if (cp != null && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !isExcluded(cp, excluded, seenNames) && (wantsRestaurant == cp.isRestaurant())) {
                    pool.add(cp);
                    seenNames.add(normName(cp.name()));
                }
            }
        } catch (Exception e) {
            log.debug("Qdrant nearby search failed for '{}': {}", destination, e.getMessage());
        }

        // 3. MySQL fallback
        if (pool.size() < max) {
            for (CandidatePlace cp : queryDatabaseCandidates(destination, typeQuery)) {
                if (!PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !isExcluded(cp, excluded, seenNames) && (wantsRestaurant == cp.isRestaurant())) {
                    pool.add(cp);
                    seenNames.add(normName(cp.name()));
                    if (pool.size() >= max * 2) {
                        break;
                    }
                }
            }
        }

        // 4. Backfill any missing or out-of-province coordinates with destination-grounded coordinates
        List<CandidatePlace> enriched = new ArrayList<>(pool.size());
        for (CandidatePlace cp : pool) {
            Double lat = cp.latitude();
            Double lng = cp.longitude();
            boolean outOfBounds = lat != null && lng != null && destCenter != null
                    && destCenter.haversineKm(new LatLng(lat, lng)) > 110.0;
            if (lat == null || lng == null || outOfBounds) {
                LatLng fallback = com.vietmate.place.client.PlacesClient.fallbackCoordinateInDestination(destination, cp.name());
                if (fallback != null) {
                    lat = fallback.latitude();
                    lng = fallback.longitude();
                }
            }
            enriched.add(new CandidatePlace(
                    cp.placeId(),
                    cp.name(),
                    cp.typeLabel(),
                    cp.placeTypeCode(),
                    cp.province(),
                    cp.address(),
                    cp.description(),
                    cp.openHours(),
                    lat,
                    lng,
                    cp.ticketPrice(),
                    cp.rating()
            ));
        }
        pool = enriched;

        if (near != null) {
            LatLng finalNear = near;
            pool.sort(Comparator.comparingDouble(cp -> distanceKmOrDefault(finalNear, cp, 50.0)));
        }
        return pool.size() <= max ? pool : pool.subList(0, max);
    }

    /**
     * Finds a real hotel / guest-house / homestay near the end-of-day anchor activity (within 15 km),
     * falling back to an area-grounded lodging stop so every multi-day trip ends Day d at an accommodation
     * and starts Day d+1 from that exact overnight stop without needing to retrain the QLoRA model.
     */
    public CandidatePlace findNearbyLodging(
            String destination,
            LatLng anchor,
            String areaHint,
            int dayNumber,
            Set<String> excludePlaceIds) {

        Set<String> excluded = mergeExcludedWithClosed(excludePlaceIds);
        Set<String> seenNames = new HashSet<>();
        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination);
        Set<String> allowedProv = allowedProvinceTokens(destination);
        String cleanArea = StringUtils.hasText(areaHint) ? areaHint.trim() : "";

        // Live Geoapify lodging search around the final evening activity of the day. The plain
        // "khách sạn <destination>" query is the one the place search page answers well; the area words of the
        // address ("Thành phố …", "Phường …") made the category search miss and return the city instead.
        for (String q : List.of("khách sạn " + destination, "nhà nghỉ homestay " + destination)) {
            List<CandidatePlace> valid = searchGeoapifyLodging(
                    q, destination, anchor, 15.0, excluded, seenNames, allowedProv, destCenter);
            if (!valid.isEmpty()) {
                return valid.get(0);
            }
        }
        log.info("No real lodging found near day {} of '{}' (area '{}')", dayNumber, destination, cleanArea);
        // No invented hotel: the caller adds an honest "choose your own hotel" stop without coordinates.
        return null;
    }

    /** A day out of town (Hội An on a Đà Nẵng trip): a search by the city name only finds places near its centre. */
    private static boolean outOfTown(LatLng anchor, LatLng destCenter) {
        return anchor != null && destCenter != null && anchor.haversineKm(destCenter) > 8.0;
    }

    /** Shared Geoapify lodging search that excludes cities, generic placeholders, closed places, and duplicates. */
    private List<CandidatePlace> searchGeoapifyLodging(
            String query,
            String destination,
            LatLng anchor,
            double maxRadiusKm,
            Set<String> excluded,
            Set<String> seenNames,
            Set<String> allowedProv,
            LatLng destCenter) {
        Double lat = anchor != null ? anchor.latitude() : (destCenter != null ? destCenter.latitude() : null);
        Double lng = anchor != null ? anchor.longitude() : (destCenter != null ? destCenter.longitude() : null);
        List<CandidatePlace> valid = new ArrayList<>();
        try {
            List<PlaceSummary> hits = placeSearchClient.search(
                    new PlaceSearchForm(truncateQuery(query), "lodging", null, null, lat, lng));
            for (PlaceSummary ps : hits) {
                if (ps == null || ps.location() == null
                        || isClosedStatus(ps.businessStatus())
                        || PlanQualityGuard.isAdministrativeName(ps.name(), destination)
                        || PlanQualityGuard.isGenericStay(ps.name())
                        || !isLodgingHit(ps)) {
                    continue;   // a city / ward result or a non-lodging place is never an overnight stop
                }
                CandidatePlace raw = fromPlaceSummary(ps, destination, "HOTEL");
                if (raw == null) {
                    continue;
                }
                CandidatePlace cp = new CandidatePlace(
                        raw.placeId(), raw.name(), "khách sạn, nhà nghỉ", "HOTEL",
                        raw.province(), raw.address(), raw.description(), "00:00-23:59",
                        raw.latitude(), raw.longitude(), BigDecimal.ZERO, raw.rating());
                if (isExcluded(cp, excluded, seenNames)
                        || !isValidTourismCandidate(cp, allowedProv, List.of(), destCenter)) {
                    continue;
                }
                if (maxRadiusKm > 0 && anchor != null && cp.latitude() != null && cp.longitude() != null
                        && anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) > maxRadiusKm) {
                    continue;
                }
                valid.add(cp);
                seenNames.add(normName(cp.name()));
            }
            if (anchor != null) {
                valid.sort(Comparator.comparingDouble(cp -> distanceKmOrDefault(anchor, cp, 30.0)));
            }
        } catch (Exception e) {
            log.debug("Lodging lookup '{}' failed for '{}': {}", query, destination, e.getMessage());
        }
        return valid;
    }

    /** A lodging result: Geoapify accommodation label, or a lodging word in the name. */
    private static boolean isLodgingHit(PlaceSummary ps) {
        String t = PlanQualityGuard.plain(ps.type());
        return t.contains("khach san") || t.contains("nha nghi") || t.contains("homestay")
                || PlanQualityGuard.looksLikeLodging(null, ps.name());
    }

    /**
     * Returns up to {@code maxCount} candidate restaurants/eateries near {@code anchor} for user comparison
     * in a BREAKFAST / LUNCH / DINNER slot, combining live API, Qdrant, MySQL, and bundled places.
     */
    public List<CandidatePlace> findNearbyMealOptions(
            String destination,
            LatLng anchor,
            String mealKind,
            Set<String> excludePlaceIds,
            int maxCount) {
        int limit = maxCount <= 0 ? 5 : maxCount;
        Set<String> excluded = mergeExcludedWithClosed(excludePlaceIds);
        Set<String> seenNames = new HashSet<>();
        List<CandidatePlace> results = new ArrayList<>();

        List<CandidatePlace> alts = findNearbyAlternatives(destination, null, "RESTAURANT", anchor, excluded, limit + 2);
        for (CandidatePlace cp : alts) {
            if (!PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                    && !isExcluded(cp, excluded, seenNames)) {
                results.add(cp);
                seenNames.add(normName(cp.name()));
            }
        }
        if (results.size() < limit) {
            for (CandidatePlace cp : queryBundledPlaces(destination, List.of(destination == null ? "" : destination),
                    tokenize("nhà hàng quán ăn đặc sản " + ("BREAKFAST".equals(mealKind) ? "ăn sáng bún phở" : "")))) {
                if (cp.isRestaurant()
                        && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !isExcluded(cp, excluded, seenNames)) {
                    results.add(cp);
                    seenNames.add(normName(cp.name()));
                    if (results.size() >= limit * 2) {
                        break;
                    }
                }
            }
        }
        if (anchor != null) {
            results.sort(Comparator.comparingDouble(cp -> distanceKmOrDefault(anchor, cp, 50.0)));
        }
        return results.size() <= limit ? results : results.subList(0, limit);
    }

    /**
     * Returns up to {@code maxCount} candidate hotels / homestays / guest-houses near {@code anchor}
     * so the user can compare features and actively choose their accommodation.
     */
    public List<CandidatePlace> findNearbyLodgingOptions(
            String destination,
            LatLng anchor,
            String areaHint,
            Set<String> excludePlaceIds,
            int maxCount) {
        int limit = maxCount <= 0 ? 5 : maxCount;
        Set<String> excluded = mergeExcludedWithClosed(excludePlaceIds);
        Set<String> seenNames = new HashSet<>();
        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination);
        Set<String> allowedProv = allowedProvinceTokens(destination);
        List<CandidatePlace> valid = new ArrayList<>();

        // 1. Live Geoapify lodging search (plain destination queries avoid area-miss city fallbacks)
        List<String> queries = new ArrayList<>();
        if (outOfTown(anchor, destCenter)) {
            queries.add("khách sạn");   // no area words: the search runs around the anchor itself
        }
        queries.add("khách sạn " + destination);
        queries.add("nhà nghỉ homestay " + destination);
        for (String q : queries) {
            valid.addAll(searchGeoapifyLodging(
                    q, destination, anchor, -1.0, excluded, seenNames, allowedProv, destCenter));
            if (valid.size() >= limit) {
                break;
            }
        }

        // 2. Bundled places_import.json + MySQL fallback for hotels/homestays
        if (valid.size() < limit) {
            for (CandidatePlace cp : queryBundledPlaces(destination, List.of(destination == null ? "" : destination),
                    tokenize("khách sạn resort homestay nhà nghỉ"))) {
                if (cp.isLodging()
                        && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !PlanQualityGuard.isGenericStay(cp.name())
                        && !isExcluded(cp, excluded, seenNames)
                        && isValidTourismCandidate(cp, allowedProv, List.of(), destCenter)) {
                    valid.add(cp);
                    seenNames.add(normName(cp.name()));
                }
            }
        }
        if (valid.size() < limit) {
            for (CandidatePlace cp : queryDatabaseCandidates(destination, "khách sạn homestay resort nhà nghỉ")) {
                if (cp.isLodging()
                        && !PlanQualityGuard.isAdministrativeName(cp.name(), destination)
                        && !PlanQualityGuard.isGenericStay(cp.name())
                        && !isExcluded(cp, excluded, seenNames)
                        && isValidTourismCandidate(cp, allowedProv, List.of(), destCenter)) {
                    valid.add(cp);
                    seenNames.add(normName(cp.name()));
                }
            }
        }

        if (anchor != null) {
            valid.sort(Comparator.comparingDouble(cp -> distanceKmOrDefault(anchor, cp, 30.0)));
        }
        return valid.size() <= limit ? valid : valid.subList(0, limit);
    }

    private static double distanceKmOrDefault(LatLng origin, CandidatePlace cp, double fallbackKm) {
        if (origin == null || cp.latitude() == null || cp.longitude() == null) {
            return fallbackKm;
        }
        return origin.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
    }

    private List<CandidatePlace> queryDatabaseCandidates(String destination, String interestsOrQuery) {
        List<CandidatePlace> dbList = queryDatabaseOnlyCandidates(destination, interestsOrQuery);
        if (dbList.size() < 20) {
            List<String> fallbackProvs = List.of(destination == null ? "" : destination.trim());
            dbList = new ArrayList<>(dbList);
            dbList.addAll(queryBundledPlaces(destination, fallbackProvs, tokenize(interestsOrQuery)));
        }
        return dbList;
    }

    private List<CandidatePlace> queryDatabaseOnlyCandidates(String destination, String interestsOrQuery) {
        try {
            PlaceEmbeddingService.DetectedLocation loc = embeddingService.detectLocation(
                    destination + " " + (interestsOrQuery == null ? "" : interestsOrQuery), destination);
            List<String> provinces = (loc != null && loc.provinces() != null && !loc.provinces().isEmpty())
                    ? loc.provinces()
                    : List.of(destination.trim());
            String placeholders = String.join(",", Collections.nCopies(provinces.size(), "?"));
            String sql = """
                    SELECT google_place_id, name, province, place_type, address, description,
                           opening_hours, latitude, longitude, ticket_price, rating
                    FROM places
                    WHERE province IN (%s)
                      AND (business_status IS NULL OR business_status NOT IN ('CLOSED_PERMANENTLY', 'CLOSED_TEMPORARILY'))
                    ORDER BY (latitude IS NOT NULL AND longitude IS NOT NULL) DESC, rating DESC, id ASC
                    LIMIT 120
                    """.formatted(placeholders);
            List<Map<String, Object>> rows = jdbc.queryForList(sql, provinces.toArray());
            if (rows.isEmpty()) {
                // Only match province or final address segment, never an arbitrary street name in another province
                rows = jdbc.queryForList("""
                        SELECT google_place_id, name, province, place_type, address, description,
                               opening_hours, latitude, longitude, ticket_price, rating
                        FROM places
                        WHERE (LOWER(province) LIKE LOWER(?) OR LOWER(address) LIKE LOWER(?))
                          AND (business_status IS NULL OR business_status NOT IN ('CLOSED_PERMANENTLY', 'CLOSED_TEMPORARILY'))
                        ORDER BY (latitude IS NOT NULL AND longitude IS NOT NULL) DESC, rating DESC, id ASC
                        LIMIT 120
                        """,
                        "%" + destination.trim() + "%",
                        "%, %" + destination.trim() + "%");
            }

            Set<String> queryWords = tokenize(interestsOrQuery);
            List<CandidatePlace> list = new ArrayList<>(rows.size());
            for (Map<String, Object> r : rows) {
                String placeType = asString(r.get("place_type"));
                list.add(new CandidatePlace(
                        asString(r.get("google_place_id")),
                        asString(r.get("name")),
                        CandidatePlace.toTypeLabel(placeType),
                        placeType,
                        asString(r.get("province")),
                        asString(r.get("address")),
                        asString(r.get("description")),
                        asString(r.get("opening_hours")),
                        asDouble(r.get("latitude")),
                        asDouble(r.get("longitude")),
                        asDecimal(r.get("ticket_price")),
                        asDecimal(r.get("rating"))
                ));
            }
            if (!queryWords.isEmpty()) {
                list.sort(Comparator.comparingInt((CandidatePlace cp) -> keywordOverlap(cp, queryWords)).reversed());
            }
            return list;
        } catch (Exception e) {
            log.debug("MySQL candidate lookup failed: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidatePlace> queryBundledPlaces(
            String destination, List<String> provinces, Set<String> queryWords) {
        List<CandidatePlace> all = loadBundledPlaces();
        if (all.isEmpty()) {
            return List.of();
        }
        String destLower = destination == null ? "" : destination.trim().toLowerCase(Locale.ROOT);
        Set<String> provLower = new HashSet<>();
        for (String p : provinces) {
            if (StringUtils.hasText(p)) {
                provLower.add(p.trim().toLowerCase(Locale.ROOT));
            }
        }
        List<CandidatePlace> matched = new ArrayList<>();
        for (CandidatePlace cp : all) {
            String p = cp.province() == null ? "" : cp.province().toLowerCase(Locale.ROOT);
            String addr = cp.address() == null ? "" : cp.address().toLowerCase(Locale.ROOT);
            String name = cp.name() == null ? "" : cp.name().toLowerCase(Locale.ROOT);
            if (provLower.contains(p)
                    || (!destLower.isEmpty() && (p.contains(destLower) || addr.contains(destLower) || name.contains(destLower)))) {
                matched.add(cp);
            }
        }
        if (!queryWords.isEmpty()) {
            matched.sort(Comparator.comparingInt((CandidatePlace cp) -> keywordOverlap(cp, queryWords)).reversed());
        }
        return matched.size() <= 80 ? matched : matched.subList(0, 80);
    }

    private List<CandidatePlace> loadBundledPlaces() {
        List<CandidatePlace> cached = bundledPlacesCache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (bundledPlacesCache != null) {
                return bundledPlacesCache;
            }
            Path p = Path.of("database", "places", "places_import.json");
            if (!Files.exists(p)) {
                bundledPlacesCache = List.of();
                return bundledPlacesCache;
            }
            try {
                ObjectMapper mapper = new ObjectMapper();
                JsonNode root = mapper.readTree(p.toFile());
                if (root == null || !root.isArray()) {
                    bundledPlacesCache = List.of();
                    return bundledPlacesCache;
                }
                List<CandidatePlace> loaded = new ArrayList<>(root.size());
                for (JsonNode n : root) {
                    String placeId = n.path("google_place_id").asText(null);
                    String name = n.path("name").asText(null);
                    if (!StringUtils.hasText(placeId) || !StringUtils.hasText(name)) {
                        continue;
                    }
                    String placeType = n.path("place_type").asText("ATTRACTION");
                    String province = n.path("province").asText("");
                    String address = n.path("address").asText(province);
                    String summary = n.path("summary").asText(null);
                    String content = n.path("content").asText(null);
                    String desc = StringUtils.hasText(summary)
                            ? summary
                            : (StringUtils.hasText(content) ? content.substring(0, Math.min(300, content.length())) : null);
                    String openTime = n.path("open_time").asText(null);
                    String closeTime = n.path("close_time").asText(null);
                    String openHours = (StringUtils.hasText(openTime) && StringUtils.hasText(closeTime))
                            ? openTime + "-" + closeTime
                            : null;
                    Double lat = n.hasNonNull("latitude") ? n.get("latitude").asDouble() : null;
                    Double lng = n.hasNonNull("longitude") ? n.get("longitude").asDouble() : null;
                    // Requirement 2.1: Leave missing ticket_price and rating as null — never fabricate defaults
                    BigDecimal ticket = n.hasNonNull("ticket_price")
                            ? BigDecimal.valueOf(n.get("ticket_price").asLong())
                            : null;
                    BigDecimal rating = n.hasNonNull("rating")
                            ? BigDecimal.valueOf(n.get("rating").asDouble()).setScale(1, RoundingMode.HALF_UP)
                            : null;
                    loaded.add(new CandidatePlace(
                            placeId,
                            name,
                            CandidatePlace.toTypeLabel(placeType),
                            placeType,
                            province,
                            address,
                            desc,
                            openHours,
                            lat,
                            lng,
                            ticket,
                            rating
                    ));
                }
                bundledPlacesCache = List.copyOf(loaded);
            } catch (Exception e) {
                log.debug("Failed to read bundled places_import.json: {}", e.getMessage());
                bundledPlacesCache = List.of();
            }
            return bundledPlacesCache;
        }
    }

    private Map<Long, DbPlaceMeta> loadDbMetaByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        try {
            String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            String sql = """
                    SELECT id, google_place_id, opening_hours, latitude, longitude, business_status
                    FROM places
                    WHERE id IN (%s)
                    """.formatted(placeholders);
            List<Map<String, Object>> rows = jdbc.queryForList(sql, ids.toArray());
            Map<Long, DbPlaceMeta> map = new HashMap<>();
            for (Map<String, Object> r : rows) {
                long id = ((Number) r.get("id")).longValue();
                map.put(id, new DbPlaceMeta(
                        asString(r.get("google_place_id")),
                        asString(r.get("opening_hours")),
                        asDouble(r.get("latitude")),
                        asDouble(r.get("longitude")),
                        asString(r.get("business_status"))
                ));
            }
            return map;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static CandidatePlace fromSearchResult(PlaceSearchResult hit, DbPlaceMeta meta) {
        if (hit == null || (meta != null && isClosedStatus(meta.businessStatus()))) {
            return null;
        }
        String googlePlaceId = (meta != null && StringUtils.hasText(meta.googlePlaceId()))
                ? meta.googlePlaceId()
                : "VNT-DB-" + hit.placeId();
        String openHours = meta != null ? meta.openingHours() : null;
        Double lat = meta != null ? meta.latitude() : null;
        Double lng = meta != null ? meta.longitude() : null;
        return new CandidatePlace(
                googlePlaceId,
                hit.name(),
                CandidatePlace.toTypeLabel(hit.placeType()),
                hit.placeType(),
                hit.province(),
                hit.address(),
                hit.description(),
                openHours,
                lat,
                lng,
                hit.ticketPrice(),
                hit.rating()
        );
    }

    private static CandidatePlace fromPlaceSummary(PlaceSummary ps, String province, String defaultTypeCode) {
        if (ps == null || isClosedStatus(ps.businessStatus())) {
            return null;
        }
        Double lat = ps.location() != null ? ps.location().latitude() : null;
        Double lng = ps.location() != null ? ps.location().longitude() : null;
        BigDecimal rating = ps.rating() != null
                ? BigDecimal.valueOf(ps.rating()).setScale(1, RoundingMode.HALF_UP)
                : null;
        return new CandidatePlace(
                ps.placeId(),
                ps.name(),
                CandidatePlace.toTypeLabel(defaultTypeCode),
                defaultTypeCode,
                province,
                ps.address(),
                ps.type() != null ? ps.type() + " tại " + province : "Địa điểm tại " + province,
                null,
                lat,
                lng,
                null,
                rating
        );
    }

    private static String canonicalKeyOf(CandidatePlace cp) {
        String key = VietnameseTextNormalizer.canonicalPlaceKey(cp.name());
        return key.isEmpty() ? normName(cp.name()) : key;
    }

    private static String buildCacheKey(
            String destination,
            RagQueryRewriter.RewrittenRagQuery rewritten,
            LatLng anchor,
            Double explicitRadiusKm,
            Set<String> excluded,
            int k) {
        String anchorPart = anchor == null ? ""
                : String.format(Locale.ROOT, "%.3f,%.3f,%.1f", anchor.latitude(), anchor.longitude(),
                        explicitRadiusKm != null ? explicitRadiusKm : rewritten.maxRadiusKm());
        List<String> sortedExcl = excluded == null ? List.of() : excluded.stream().sorted().toList();
        return VietnameseTextNormalizer.normalizeAscii(destination)
                + "|" + rewritten.sightQuery()
                + "|" + rewritten.mealQuery()
                + "|" + String.join(",", rewritten.specialRequestCodes())
                + "|" + anchorPart
                + "|" + String.join(",", sortedExcl)
                + "|" + k;
    }

    private static boolean tryRegisterCandidate(
            CandidatePlace cp,
            Set<String> excludedIds,
            Set<String> seenCanonicalKeys,
            Map<String, CandidatePlace> pool,
            Set<String> allowedProvinceTokens,
            List<String> subRegionKeywords,
            LatLng destCenter,
            LatLng anchor,
            double maxRadiusKm,
            Collection<String> specialCodes) {

        if (cp == null || !StringUtils.hasText(cp.placeId()) || !StringUtils.hasText(cp.name())) {
            return false;
        }
        if (excludedIds.contains(cp.placeId()) || PlanQualityGuard.isAdministrativeName(cp.name(), "")) {
            return false;
        }
        String cKey = canonicalKeyOf(cp);
        if (seenCanonicalKeys.contains(cKey)) {
            return false;
        }
        if (!isValidTourismCandidate(cp, allowedProvinceTokens, subRegionKeywords, destCenter)) {
            return false;
        }
        if (anchor != null && maxRadiusKm > 0 && cp.latitude() != null && cp.longitude() != null) {
            double distKm = anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
            if (distKm > maxRadiusKm) {
                return false;
            }
        }
        PlaceDocument doc = PlaceMetadataExtractor.fromCandidate(cp);
        if (!SpecialRequestCatalog.passesRagPreFilter(cp, doc, specialCodes)) {
            return false;
        }
        // Requirement 2.7: Deduplicate sights sharing the exact same map point (< 40m)
        if (!cp.isRestaurant() && !cp.isLodging() && cp.latitude() != null && cp.longitude() != null) {
            LatLng pt = new LatLng(cp.latitude(), cp.longitude());
            boolean nearDuplicatePoint = pool.values().stream()
                    .filter(existing -> !existing.isRestaurant() && !existing.isLodging()
                            && existing.latitude() != null && existing.longitude() != null)
                    .anyMatch(existing -> pt.haversineKm(new LatLng(existing.latitude(), existing.longitude())) < 0.04);
            if (nearDuplicatePoint) {
                return false;
            }
        }
        seenCanonicalKeys.add(cKey);
        pool.put(cp.placeId(), cp);
        return true;
    }

    private List<CandidatePlace> queryBundledBm25PreFiltered(
            String destination,
            RagQueryRewriter.RewrittenRagQuery rewritten,
            Set<String> allowedProvinceTokens,
            List<String> subRegionKeywords,
            LatLng destCenter,
            LatLng anchor,
            double maxRadiusKm,
            Collection<String> specialCodes,
            int maxHits) {

        VietnameseBm25Index index = getOrBuildBundledBm25Index();
        if (index.size() == 0) {
            return List.of();
        }
        List<PlaceDocument> allDocs = index.documents();
        List<Integer> sightPreFilteredIndices = new ArrayList<>();
        List<Integer> mealPreFilteredIndices = new ArrayList<>();

        for (int i = 0; i < allDocs.size(); i++) {
            PlaceDocument d = allDocs.get(i);
            CandidatePlace cp = d.candidate();
            if (cp == null || !isValidTourismCandidate(cp, allowedProvinceTokens, subRegionKeywords, destCenter)) {
                continue;
            }
            if (anchor != null && maxRadiusKm > 0 && cp.latitude() != null && cp.longitude() != null) {
                if (anchor.haversineKm(new LatLng(cp.latitude(), cp.longitude())) > maxRadiusKm) {
                    continue;
                }
            }
            if (!SpecialRequestCatalog.passesRagPreFilter(cp, d, specialCodes)) {
                continue;
            }
            if (cp.isRestaurant()) {
                mealPreFilteredIndices.add(i);
            } else if (!cp.isLodging()) {
                sightPreFilteredIndices.add(i);
            }
        }

        List<CandidatePlace> out = new ArrayList<>(maxHits);
        for (VietnameseBm25Index.ScoredDoc sd : index.search(rewritten.sightQuery(), sightPreFilteredIndices, maxHits)) {
            out.add(sd.doc().candidate());
        }
        for (VietnameseBm25Index.ScoredDoc sd : index.search(rewritten.mealQuery(), mealPreFilteredIndices, Math.max(12, maxHits / 2))) {
            out.add(sd.doc().candidate());
        }
        return out;
    }

    private VietnameseBm25Index getOrBuildBundledBm25Index() {
        VietnameseBm25Index cached = bundledBm25Cache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (bundledBm25Cache != null) {
                return bundledBm25Cache;
            }
            List<CandidatePlace> all = loadBundledPlaces();
            List<PlaceDocument> docs = new ArrayList<>(all.size());
            for (CandidatePlace cp : all) {
                docs.add(PlaceMetadataExtractor.fromCandidate(cp));
            }
            bundledBm25Cache = new VietnameseBm25Index(docs);
            return bundledBm25Cache;
        }
    }

    /**
     * Requirement 2.3 & 2.7 & Tasks 4-5: Hybrid BM25 + Vector score fusion followed by MMR-style selection
     * balancing relevance, coordinate availability, category diversity, suburban corridor cohesion (never
     * mixing opposite exurban districts like Ba Vì + Mỹ Đức), cafe exclusion/cap, and cluster ordering.
     */
    private static List<CandidatePlace> rerankAndDiversifyPool(
            List<CandidatePlace> pool,
            RagQueryRewriter.RewrittenRagQuery rewritten,
            Map<String, Double> vectorScoreByKey,
            Map<String, Integer> vectorRankByKey,
            boolean hasVectorSignal,
            LatLng anchor,
            List<String> specialCodes,
            int days,
            boolean allowCafe,
            int sightTarget,
            int restaurantTarget,
            int totalTarget) {

        if (pool.isEmpty()) {
            return List.of();
        }
        List<PlaceDocument> nonCafeSightDocs = new ArrayList<>();
        List<PlaceDocument> cafeDocs = new ArrayList<>();
        List<PlaceDocument> mealDocs = new ArrayList<>();
        for (CandidatePlace cp : pool) {
            if (cp.isLodging()) {
                continue;
            }
            PlaceDocument doc = PlaceMetadataExtractor.fromCandidate(cp);
            if (cp.isRestaurant()) {
                mealDocs.add(doc);
            } else if (PlanQualityGuard.looksLikeCafe(cp, cp.name(), cp.placeTypeCode())) {
                cafeDocs.add(doc);
            } else {
                nonCafeSightDocs.add(doc);
            }
        }

        List<PlaceDocument> sightDocs = new ArrayList<>(nonCafeSightDocs);
        if (allowCafe && !cafeDocs.isEmpty()) {
            // Even when user asks for cafes, include at most 1 cafe candidate
            sightDocs.add(cafeDocs.get(0));
        } else if (sightDocs.size() < Math.min(6, sightTarget) && !cafeDocs.isEmpty()) {
            sightDocs.add(cafeDocs.get(0));
        }

        Map<String, Double> baseSightScore = computeHybridBaseScores(
                sightDocs, rewritten.sightQuery(), vectorScoreByKey, vectorRankByKey, hasVectorSignal, specialCodes);
        Map<String, Double> baseMealScore = computeHybridBaseScores(
                mealDocs, rewritten.mealQuery(), vectorScoreByKey, vectorRankByKey, hasVectorSignal, specialCodes);

        boolean tightCluster = specialCodes.contains("nearby_cluster") || specialCodes.contains("motion_sick");
        double geoScaleKm = tightCluster ? 8.0 : 20.0;
        double geoWeight = tightCluster ? 0.16 : 0.08;
        int maxExurbanCorridors = tightCluster ? 0 : (days >= 4 ? 2 : 1);

        List<PlaceDocument> selectedSights = selectDiverseAndClose(
                sightDocs, baseSightScore, anchor, geoScaleKm, geoWeight, true, maxExurbanCorridors, sightTarget);
        selectedSights = orderSightsByAreaCluster(selectedSights, anchor);
        List<PlaceDocument> selectedMeals = selectDiverseAndClose(
                mealDocs, baseMealScore, anchor, geoScaleKm, geoWeight * 0.8, false, 2, restaurantTarget);

        List<CandidatePlace> combined = new ArrayList<>(totalTarget);
        selectedSights.forEach(d -> combined.add(d.candidate()));
        selectedMeals.forEach(d -> combined.add(d.candidate()));

        // Top up from remaining pool if one bucket was smaller than target while total < totalTarget
        if (combined.size() < totalTarget && pool.size() > combined.size()) {
            Set<String> pickedIds = new HashSet<>();
            combined.forEach(c -> pickedIds.add(c.placeId()));
            for (PlaceDocument d : sightDocs) {
                if (combined.size() >= totalTarget) {
                    break;
                }
                if (pickedIds.add(d.placeId())) {
                    combined.add(d.candidate());
                }
            }
            for (PlaceDocument d : mealDocs) {
                if (combined.size() >= totalTarget) {
                    break;
                }
                if (pickedIds.add(d.placeId())) {
                    combined.add(d.candidate());
                }
            }
        }
        return combined.size() <= totalTarget ? combined : combined.subList(0, totalTarget);
    }

    private static boolean mentionsCafe(String interests, String extraPrompt) {
        String hay = " " + stripPlain((interests == null ? "" : interests) + " " + (extraPrompt == null ? "" : extraPrompt)) + " ";
        return hay.contains(" ca phe ") || hay.contains(" cafe ") || hay.contains(" coffee ") || hay.contains(" tra sua ");
    }

    private static Map<String, Double> computeHybridBaseScores(
            List<PlaceDocument> docs,
            String query,
            Map<String, Double> vectorScoreByKey,
            Map<String, Integer> vectorRankByKey,
            boolean hasVectorSignal,
            List<String> specialCodes) {

        Map<String, Double> out = new HashMap<>(docs.size() * 2);
        if (docs.isEmpty()) {
            return out;
        }
        VietnameseBm25Index localIndex = new VietnameseBm25Index(docs);
        List<Integer> allIdx = new ArrayList<>(docs.size());
        for (int i = 0; i < docs.size(); i++) {
            allIdx.add(i);
        }
        List<VietnameseBm25Index.ScoredDoc> bm25Hits = localIndex.search(query, allIdx, docs.size());
        Map<String, Double> bm25NormById = new HashMap<>();
        Map<String, Integer> bm25RankById = new HashMap<>();
        for (int r = 0; r < bm25Hits.size(); r++) {
            VietnameseBm25Index.ScoredDoc sd = bm25Hits.get(r);
            if (sd.doc().placeId() != null) {
                bm25NormById.put(sd.doc().placeId(), sd.normalizedScore());
                if (sd.bm25Score() > 0.0) {
                    bm25RankById.put(sd.doc().placeId(), r + 1);
                }
            }
        }

        for (PlaceDocument d : docs) {
            String cKey = canonicalKeyOf(d.candidate());
            double vecScore = vectorScoreByKey.getOrDefault(cKey, 0.0);
            int vecRank = vectorRankByKey.getOrDefault(cKey, 0);
            double bm25Norm = bm25NormById.getOrDefault(d.placeId(), 0.0);
            int bm25Rank = bm25RankById.getOrDefault(d.placeId(), 0);

            double hybrid = VietnameseBm25Index.fuseHybridScore(
                    vecScore, vecRank, bm25Norm, bm25Rank, hasVectorSignal && vecRank > 0);
            double prefBoost = SpecialRequestCatalog.computeRagPreferenceBoost(d.candidate(), d, specialCodes);
            double ratingBonus = d.rating() != null
                    ? 0.04 * Math.min(1.0, Math.max(0.0, (d.rating().doubleValue() - 3.5) / 1.5))
                    : 0.01;
            // Prioritize candidates that already have trustworthy coordinates so routing & idle-fill work reliably
            double coordBonus = (d.latitude() != null && d.longitude() != null) ? 0.14 : 0.0;
            out.put(d.placeId(), hybrid + prefBoost + ratingBonus + coordBonus);
        }
        return out;
    }

    private static List<PlaceDocument> selectDiverseAndClose(
            List<PlaceDocument> candidates,
            Map<String, Double> baseScores,
            LatLng anchor,
            double geoScaleKm,
            double geoWeight,
            boolean diversifyCategories,
            int maxExurbanCorridors,
            int limit) {

        if (candidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        boolean hasUrbanCore = candidates.stream().anyMatch(d -> exurbanCorridorOf(d, anchor) == null);
        List<PlaceDocument> remaining = new ArrayList<>(candidates);
        List<PlaceDocument> selected = new ArrayList<>(Math.min(limit, candidates.size()));
        Map<String, Integer> typeCounts = new HashMap<>();
        Set<String> chosenCorridors = new HashSet<>();

        while (!remaining.isEmpty() && selected.size() < limit) {
            LatLng clusterCenter = computeCentroid(selected, anchor);
            int bestIdx = 0;
            double bestUtility = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < remaining.size(); i++) {
                PlaceDocument d = remaining.get(i);
                double score = baseScores.getOrDefault(d.placeId(), 0.0);

                // Category diversity penalty (MMR): avoid repeating the exact same place_type 6+ times in a row
                if (diversifyCategories && d.placeType() != null) {
                    int sameType = typeCounts.getOrDefault(d.placeType(), 0);
                    if (sameType >= 2) {
                        score -= 0.055 * (sameType - 1);
                    } else if (sameType == 0) {
                        score += 0.025;
                    }
                }

                // Corridor cohesion: prefer inner-city core first and prevent mixing far opposite suburban districts
                // (e.g., Huyện Ba Vì 55km west + Huyện Mỹ Đức 55km south in Hà Nội)
                if (diversifyCategories && hasUrbanCore) {
                    String corridor = exurbanCorridorOf(d, anchor);
                    if (corridor == null) {
                        score += 0.08;
                    } else if (chosenCorridors.contains(corridor)) {
                        score += 0.02;
                    } else if (chosenCorridors.size() >= maxExurbanCorridors) {
                        score -= 0.45;
                    }
                }

                // Geographic proximity bonus to cluster centroid / hotel anchor
                if (clusterCenter != null && d.latitude() != null && d.longitude() != null) {
                    double distKm = clusterCenter.haversineKm(new LatLng(d.latitude(), d.longitude()));
                    score += geoWeight * Math.exp(-distKm / geoScaleKm);
                }

                if (score > bestUtility) {
                    bestUtility = score;
                    bestIdx = i;
                }
            }

            PlaceDocument chosen = remaining.remove(bestIdx);
            selected.add(chosen);
            if (chosen.placeType() != null) {
                typeCounts.merge(chosen.placeType(), 1, Integer::sum);
            }
            String corr = exurbanCorridorOf(chosen, anchor);
            if (corr != null) {
                chosenCorridors.add(corr);
            }
        }
        return selected;
    }

    /**
     * Returns null for central/inner-city stops, or a corridor identifier for distant rural/suburban districts
     * so opposite-direction excursions (e.g. Ba Vì vs Mỹ Đức vs Sóc Sơn) are not mixed together.
     */
    static String exurbanCorridorOf(PlaceDocument d, LatLng anchor) {
        if (d == null) {
            return null;
        }
        String dist = stripPlain(d.cityOrDistrict());
        String prov = stripPlain(d.province());
        boolean isMetroWithSuburbs = prov.contains("ha noi") || prov.contains("ho chi minh") || prov.contains("da nang");
        if (isMetroWithSuburbs && !dist.isEmpty()) {
            if (dist.contains("ba vi") || dist.contains("son tay") || dist.contains("thach that") || dist.contains("quoc oai")) {
                return "EXURBAN_WEST_BAVI";
            }
            if (dist.contains("my duc") || dist.contains("ung hoa") || dist.contains("chuong my")
                    || dist.contains("phu xuyen") || dist.contains("thuong tin")) {
                return "EXURBAN_SOUTH_MYDUC";
            }
            if (dist.contains("soc son") || dist.contains("me linh") || dist.contains("dong anh")) {
                return "EXURBAN_NORTH_SOCSON";
            }
            if (dist.contains("gia lam")) {
                return "EXURBAN_EAST_GIALAM";
            }
            if (dist.contains("can gio") || dist.contains("cu chi")) {
                return "EXURBAN_" + dist.replace(" ", "_");
            }
        }
        if (anchor != null && d.latitude() != null && d.longitude() != null) {
            double km = anchor.haversineKm(new LatLng(d.latitude(), d.longitude()));
            if (km > 22.0 && isMetroWithSuburbs) {
                double dLat = d.latitude() - anchor.latitude();
                double dLng = d.longitude() - anchor.longitude();
                return Math.abs(dLat) >= Math.abs(dLng)
                        ? (dLat >= 0 ? "EXURBAN_NORTH" : "EXURBAN_SOUTH")
                        : (dLng >= 0 ? "EXURBAN_EAST" : "EXURBAN_WEST");
            }
        }
        return null;
    }

    /**
     * Groups selected sights spatially (nearest-neighbor / area cluster chain starting near {@code anchor})
     * so nearby stops appear consecutively in the prompt and day-bucketing keeps each day in one area.
     */
    private static List<PlaceDocument> orderSightsByAreaCluster(List<PlaceDocument> sights, LatLng anchor) {
        if (sights.size() <= 2) {
            return sights;
        }
        List<PlaceDocument> withCoords = new ArrayList<>();
        List<PlaceDocument> withoutCoords = new ArrayList<>();
        for (PlaceDocument d : sights) {
            if (d.latitude() != null && d.longitude() != null) {
                withCoords.add(d);
            } else {
                withoutCoords.add(d);
            }
        }
        if (withCoords.size() <= 1) {
            withoutCoords.sort(Comparator.comparing(d -> d.cityOrDistrict() == null ? "" : d.cityOrDistrict()));
            List<PlaceDocument> merged = new ArrayList<>(sights.size());
            merged.addAll(withCoords);
            merged.addAll(withoutCoords);
            return merged;
        }
        List<PlaceDocument> ordered = new ArrayList<>(sights.size());
        List<PlaceDocument> pool = new ArrayList<>(withCoords);
        // Start from the central sight closest to anchor (or the highest-ranked sight if anchor is null)
        PlaceDocument cur = anchor == null ? pool.remove(0) : pool.stream()
                .min(Comparator.comparingDouble(d -> anchor.haversineKm(new LatLng(d.latitude(), d.longitude()))))
                .orElse(pool.get(0));
        pool.remove(cur);
        ordered.add(cur);
        while (!pool.isEmpty()) {
            LatLng curLoc = new LatLng(cur.latitude(), cur.longitude());
            String curArea = stripPlain(cur.cityOrDistrict());
            PlaceDocument next = pool.stream()
                    .min(Comparator.comparingDouble(d -> {
                        double km = curLoc.haversineKm(new LatLng(d.latitude(), d.longitude()));
                        boolean sameArea = !curArea.isEmpty() && curArea.equals(stripPlain(d.cityOrDistrict()));
                        return sameArea ? km * 0.7 : km;
                    }))
                    .orElse(pool.get(0));
            pool.remove(next);
            ordered.add(next);
            cur = next;
        }
        withoutCoords.sort(Comparator.comparing(d -> d.cityOrDistrict() == null ? "" : d.cityOrDistrict()));
        ordered.addAll(withoutCoords);
        return ordered;
    }

    private static LatLng computeCentroid(List<PlaceDocument> selected, LatLng fallbackAnchor) {
        double sumLat = 0.0;
        double sumLng = 0.0;
        int n = 0;
        for (PlaceDocument d : selected) {
            if (d.latitude() != null && d.longitude() != null) {
                sumLat += d.latitude();
                sumLng += d.longitude();
                n++;
            }
        }
        if (n == 0) {
            return fallbackAnchor;
        }
        if (fallbackAnchor != null) {
            sumLat += fallbackAnchor.latitude();
            sumLng += fallbackAnchor.longitude();
            n++;
        }
        return new LatLng(sumLat / n, sumLng / n);
    }

    private static boolean isExcluded(CandidatePlace cp, Set<String> excludedIds, Set<String> seenNames) {
        if (cp == null || !StringUtils.hasText(cp.placeId()) || !StringUtils.hasText(cp.name())) {
            return true;
        }
        if (!com.vietmate.place.client.PlaceSearchClient.isLatin(cp.name())) {
            return true;   // a name in Korean / Chinese / Japanese … letters (e.g. a row cached earlier) is never offered
        }
        if (excludedIds.contains(cp.placeId())
                || excludedIds.contains(CLOSED_NAME_PREFIX + normName(cp.name()))) {
            return true;
        }
        return seenNames.contains(normName(cp.name()));
    }

    /**
     * Filters out OSM street/spam records ("Hoang Van Thu Street", "Aucune attraction touristique")
     * and cross-province street-name collisions ("1102 Đê Hà Giang, Thành phố Hòa Bình, Hoà Bình").
     */
    static boolean isValidTourismCandidate(
            CandidatePlace cp,
            Set<String> allowedProvinceTokens,
            List<String> subRegionKeywords,
            LatLng destCenter) {
        if (cp == null || !StringUtils.hasText(cp.name())) {
            return false;
        }
        if (PlanQualityGuard.isAdministrativeName(cp.name(), "") || PlanQualityGuard.isGenericStay(cp.name())) {
            return false;
        }
        if (isClosedText(cp.name()) || isClosedText(cp.openHours())) {
            return false;
        }
        String nameLow = cp.name().trim().toLowerCase(Locale.ROOT);
        if (nameLow.contains("aucune attraction")
                || nameLow.contains("no tourist")
                || nameLow.contains("unnamed")
                // notes that map editors left in the name field ("impossible to pass, blocked" in Sa Pa)
                || nameLow.matches(".*\\b(impossible|blocked|no entry|private property|under construction|abandoned)\\b.*")
                || nameLow.equals("town square")
                || nameLow.endsWith(" street")
                || nameLow.endsWith(" road")
                || nameLow.endsWith(" highway")
                || nameLow.matches("^(ql|tl|đt|dt)\\s*\\d+.*")) {
            return false;
        }
        if ((nameLow.startsWith("đường ") || nameLow.startsWith("phố "))
                && !nameLow.contains("phố cổ")
                && !nameLow.contains("phố đi bộ")
                && !nameLow.contains("phố ẩm thực")
                && !nameLow.contains("phố đêm")
                && !nameLow.contains("phố bích họa")
                && !nameLow.contains("đường sách")
                && !nameLow.contains("đường hoa")
                && !nameLow.contains("đường gốm")) {
            return false;
        }
        if (destCenter != null && cp.latitude() != null && cp.longitude() != null) {
            double distKm = destCenter.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
            if (distKm > 110.0) {
                return false;
            }
        }
        // Check final province segment in address so "1102 Đê Hà Giang, TP Hòa Bình, Hoà Bình" is rejected for "Hà Giang"
        if (StringUtils.hasText(cp.address()) && !allowedProvinceTokens.isEmpty()) {
            String[] parts = cp.address().split(",");
            List<String> trimmed = new ArrayList<>();
            for (String p : parts) {
                String s = stripPlain(p);
                if (!s.isEmpty() && !s.equals("viet nam") && !s.equals("vietnam") && !s.matches("^\\d{5,6}$")) {
                    trimmed.add(s);
                }
            }
            if (!trimmed.isEmpty()) {
                String tailProv = trimmed.get(trimmed.size() - 1);
                boolean tailMatches = allowedProvinceTokens.stream().anyMatch(tailProv::contains);
                if (!tailMatches && (trimmed.size() >= 2 || isOtherProvince(cp.province(), allowedProvinceTokens))) {
                    return false;
                }
            } else if (isOtherProvince(cp.province(), allowedProvinceTokens)) {
                return false;
            }
        } else if (isOtherProvince(cp.province(), allowedProvinceTokens)) {
            return false;
        }
        if (subRegionKeywords != null && !subRegionKeywords.isEmpty()) {
            String hay = stripPlain((cp.name() == null ? "" : cp.name()) + " " + (cp.address() == null ? "" : cp.address()));
            return subRegionKeywords.stream().anyMatch(hay::contains);
        }
        return true;
    }

    /**
     * Some rows hold only the district (", Huyện Quế Võ"), so the address cannot tell the province: the province
     * column decides. Otherwise a long trip to Nha Trang was filled with places of Bắc Ninh and Quảng Trị.
     */
    private static boolean isOtherProvince(String province, Set<String> allowedProvinceTokens) {
        if (!StringUtils.hasText(province) || allowedProvinceTokens.isEmpty()) {
            return false;
        }
        String p = stripPlain(province);
        return allowedProvinceTokens.stream().noneMatch(t -> p.contains(t) || t.contains(p));
    }

    private static Set<String> allowedProvinceTokens(String destination) {
        if (!StringUtils.hasText(destination)) {
            return Set.of();
        }
        String d = stripPlain(destination);
        Set<String> tokens = new HashSet<>();
        tokens.add(d);
        for (String part : destination.split("[,–—/&+]|\\s-\\s")) {   // "Hải Phòng – Cát Bà": each part counts
            String p = areaName(part);
            if (p.length() >= 3) {
                tokens.add(p);
            }
        }
        if (d.contains("ha giang") || d.contains("dong van") || d.contains("quan ba") || d.contains("meo vac")) {
            tokens.addAll(List.of("ha giang", "tuyen quang", "dong van", "quan ba", "meo vac", "yen minh", "vi xuyen"));
        } else if (d.contains("da lat") || d.contains("lam dong") || d.contains("mui ne") || d.contains("phan thiet")) {
            tokens.addAll(List.of("lam dong", "da lat", "binh thuan", "phan thiet", "mui ne", "dak nong"));
        } else if (d.contains("hoi an") || d.contains("da nang") || d.contains("quang nam")) {
            tokens.addAll(List.of("da nang", "quang nam", "hoi an"));
        } else if (d.contains("hue") || d.contains("thua thien")) {
            tokens.addAll(List.of("hue", "thua thien", "huong thuy", "huong tra", "phu vang", "phu loc", "phong dien", "quang dien", "a luoi", "nam dong", "thuan hoa", "phu xuan"));
        } else if (d.contains("sa pa") || d.contains("sapa") || d.contains("lao cai")) {
            tokens.addAll(List.of("lao cai", "sa pa", "sapa", "yen bai"));
        } else if (d.contains("nha trang") || d.contains("khanh hoa")) {
            tokens.addAll(List.of("khanh hoa", "nha trang", "cam ranh", "ninh thuan"));
        } else if (d.contains("phu quoc") || d.contains("kien giang") || d.contains("an giang")) {
            tokens.addAll(List.of("phu quoc", "kien giang", "an giang"));
        } else if (d.contains("quy nhon") || d.contains("binh dinh") || d.contains("gia lai")) {
            tokens.addAll(List.of("gia lai", "binh dinh", "quy nhon", "qui nhon", "pleiku"));
        } else if (d.contains("vung tau") || d.contains("ho chi minh") || d.contains("sai gon")) {
            tokens.addAll(List.of("ho chi minh", "vung tau", "ba ria", "binh duong", "sai gon"));
        } else if (d.contains("ha long") || d.contains("quang ninh")) {
            tokens.addAll(List.of("quang ninh", "ha long", "cam pha", "van don"));
        } else if (d.contains("phong nha") || d.contains("quang binh") || d.contains("quang tri")) {
            tokens.addAll(List.of("quang binh", "quang tri", "dong hoi", "phong nha", "bo trach"));
        } else if (d.contains("phu yen") || d.contains("tuy hoa") || d.contains("dak lak")) {
            tokens.addAll(List.of("dak lak", "phu yen", "tuy hoa", "buon ma thuot"));
        }
        return tokens;
    }

    private static List<String> subRegionKeywordsFor(String destination) {
        if (!StringUtils.hasText(destination)) {
            return List.of();
        }
        String d = stripPlain(destination);
        if (d.contains("ha giang")) {
            return List.of("ha giang", "dong van", "quan ba", "meo vac", "yen minh", "vi xuyen", "hoang su phi", "lung cu", "ma pi leng");
        }
        if (d.contains("da lat")) {
            return List.of("da lat", "lac duong", "duc trong", "xuan huong", "tuyen lam", "cau dat", "langbiang");
        }
        if (d.contains("mui ne") || d.contains("phan thiet")) {
            return List.of("mui ne", "phan thiet", "ham tien", "binh thuan", "bau trang");
        }
        if (d.contains("hoi an")) {
            return List.of("hoi an", "cam chau", "cam thanh", "cam nam", "an bang", "cu lao cham", "my son");
        }
        if (d.contains("sa pa") || d.contains("sapa")) {
            return List.of("sa pa", "sapa", "fansipan", "cat cat", "ta van", "lao chai", "o quy ho");
        }
        if (d.contains("phu quoc")) {
            return List.of("phu quoc", "duong dong", "an thoi", "ham ninh", "ganh dau", "hon thom", "bai sao");
        }
        if (d.contains("quy nhon")) {
            return List.of("quy nhon", "qui nhon", "ky co", "eo gio", "nhon ly", "ghenh rang", "thap doi");
        }
        if (d.contains("vung tau")) {
            return List.of("vung tau", "bai sau", "bai truoc", "ho tram", "con dao", "ba ria");
        }
        return List.of();
    }

    private static String stripPlain(String s) {
        if (s == null) {
            return "";
        }
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private static String normName(String name) {
        return PlanQualityGuard.compactNameKey(name);
    }

    private static String buildSearchQuery(String destination, String interestsOrQuery) {
        if (!StringUtils.hasText(interestsOrQuery)) {
            return "điểm tham quan du lịch nổi tiếng tại " + destination;
        }
        return interestsOrQuery.trim() + " tại " + destination;
    }

    private static String truncateQuery(String q) {
        if (q == null) {
            return "";
        }
        String t = q.trim();
        return t.length() <= 95 ? t : t.substring(0, 95);
    }

    private static Set<String> tokenize(String text) {
        if (!StringUtils.hasText(text)) {
            return Set.of();
        }
        String[] parts = text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        Set<String> out = new HashSet<>();
        for (String p : parts) {
            if (p.length() >= 2) {
                out.add(p);
            }
        }
        return out;
    }

    private static int keywordOverlap(CandidatePlace cp, Set<String> words) {
        String hay = ((cp.name() == null ? "" : cp.name()) + " "
                + (cp.typeLabel() == null ? "" : cp.typeLabel()) + " "
                + (cp.description() == null ? "" : cp.description())).toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String w : words) {
            if (hay.contains(w)) {
                hits++;
            }
        }
        return hits;
    }

    private static String asString(Object o) {
        return o == null ? null : o.toString();
    }

    private static Double asDouble(Object o) {
        return o instanceof Number n ? n.doubleValue() : null;
    }

    private static BigDecimal asDecimal(Object o) {
        if (o instanceof BigDecimal bd) {
            return bd;
        }
        if (o instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        return null;
    }

    private volatile Set<String> closedPlaceIdsCache = Set.of();
    private volatile long closedPlaceIdsLoadedAtMs = 0L;
    private static final long CLOSED_IDS_TTL_MS = 5 * 60_000L;

    private Set<String> mergeExcludedWithClosed(Set<String> excludePlaceIds) {
        Set<String> closed = loadClosedPlaceIds();
        if (closed.isEmpty()) {
            return excludePlaceIds == null ? Set.of() : new HashSet<>(excludePlaceIds);
        }
        Set<String> merged = new HashSet<>(closed);
        if (excludePlaceIds != null) {
            merged.addAll(excludePlaceIds);
        }
        return merged;
    }

    private Set<String> loadClosedPlaceIds() {
        if (jdbc == null) {
            return Set.of();
        }
        long now = System.currentTimeMillis();
        if (now - closedPlaceIdsLoadedAtMs < CLOSED_IDS_TTL_MS && closedPlaceIdsLoadedAtMs > 0L) {
            return closedPlaceIdsCache;
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT google_place_id, name
                    FROM places
                    WHERE business_status IN ('CLOSED_PERMANENTLY', 'CLOSED_TEMPORARILY')
                      AND google_place_id IS NOT NULL
                    """);
            Set<String> ids = new HashSet<>(rows.size());
            for (Map<String, Object> r : rows) {
                String gid = asString(r.get("google_place_id"));
                if (StringUtils.hasText(gid)) {
                    ids.add(gid.trim());
                }
                String closedName = asString(r.get("name"));
                if (StringUtils.hasText(closedName)) {
                    ids.add(CLOSED_NAME_PREFIX + normName(closedName));   // same place under another id (Qdrant, OSM)
                }
            }
            closedPlaceIdsCache = Set.copyOf(ids);
            closedPlaceIdsLoadedAtMs = now;
            return closedPlaceIdsCache;
        } catch (Exception e) {
            return Set.of();
        }
    }

    static final String CLOSED_NAME_PREFIX = "closed-name:";

    /**
     * Stores a place reported as closed (CLOSED_PERMANENTLY) so it is left out of every later suggestion,
     * by its id and by its name. A place already in the table only gets the new status.
     */
    public void markPlaceClosed(String placeId, String name, String address, String province,
                                String placeType, Double latitude, Double longitude) {
        if (jdbc == null || !StringUtils.hasText(placeId) || !StringUtils.hasText(name)) {
            return;
        }
        jdbc.update("""
                INSERT INTO places (google_place_id, source, name, address, province, place_type,
                                    latitude, longitude, business_status)
                VALUES (?, 'GOOGLE', ?, ?, ?, ?, ?, ?, 'CLOSED_PERMANENTLY')
                ON DUPLICATE KEY UPDATE business_status = 'CLOSED_PERMANENTLY'
                """,
                cut(placeId.trim(), 255), cut(name.trim(), 200), cut(address, 300), cut(province, 100),
                placeType, latitude, longitude);
        closedPlaceIdsLoadedAtMs = 0L;   // reload the closed list on the next search
        log.info("Place {} '{}' reported closed", placeId, name);
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    static boolean isClosedStatus(String businessStatus) {
        if (!StringUtils.hasText(businessStatus)) {
            return false;
        }
        String st = businessStatus.trim().toUpperCase(Locale.ROOT);
        return "CLOSED_PERMANENTLY".equals(st) || "CLOSED_TEMPORARILY".equals(st);
    }

    static boolean isClosedText(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String low = text.trim().toLowerCase(Locale.ROOT);
        return low.contains("đóng cửa tạm thời")
                || low.contains("đóng cửa vĩnh viễn")
                || low.contains("tạm đóng cửa")
                || low.contains("tạm dừng hoạt động")
                || low.contains("ngừng hoạt động")
                || low.contains("dừng hoạt động")
                || low.contains("permanently closed")
                || low.contains("temporarily closed");
    }

    private record DbPlaceMeta(
            String googlePlaceId,
            String openingHours,
            Double latitude,
            Double longitude,
            String businessStatus) { }
}

