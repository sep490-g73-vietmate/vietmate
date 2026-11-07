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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Builds the ~20 candidate places for AI itinerary generation, partial regeneration and fix suggestions
 * by combining Qdrant semantic search ({@link PlaceEmbeddingService}), the team place database in MySQL
 * ({@code places.source = 'PLACE_DB'}), and live Places API search ({@link PlaceSearchClient}, API-02)
 * (GBR-04, UC041, UC042, UC044).
 */
@Service
public class PlaceCandidateService {

    private static final Logger log = LoggerFactory.getLogger(PlaceCandidateService.class);

    public static final int DEFAULT_CANDIDATE_COUNT = 20;
    public static final int DEFAULT_RESTAURANT_QUOTA = 6;

    private final PlaceEmbeddingService embeddingService;
    private final PlaceSearchClient placeSearchClient;
    private final JdbcTemplate jdbc;
    private volatile List<CandidatePlace> bundledPlacesCache;

    public PlaceCandidateService(
            PlaceEmbeddingService embeddingService,
            PlaceSearchClient placeSearchClient,
            JdbcTemplate jdbc) {
        this.embeddingService = embeddingService;
        this.placeSearchClient = placeSearchClient;
        this.jdbc = jdbc;
    }

    /**
     * Retrieves up to {@code totalCount} (default 20) candidate places (~14 sights + ~6 restaurants)
     * for a destination and user interests/request, combining Qdrant + MySQL PLACE_DB + Places API (API-02).
     */
    public List<CandidatePlace> retrieveCandidates(
            String destination,
            String interestsOrQuery,
            Set<String> excludePlaceIds,
            int totalCount,
            long shuffleSeed) {

        int k = totalCount <= 0 ? DEFAULT_CANDIDATE_COUNT : totalCount;
        int restaurantTarget = Math.min(DEFAULT_RESTAURANT_QUOTA, Math.max(2, k / 3));
        int sightTarget = k - restaurantTarget;
        Set<String> excluded = excludePlaceIds == null ? Set.of() : excludePlaceIds;

        String searchQuery = buildSearchQuery(destination, interestsOrQuery);
        Map<String, CandidatePlace> sights = new LinkedHashMap<>();
        Map<String, CandidatePlace> foods = new LinkedHashMap<>();
        Set<String> seenNames = new HashSet<>();

        // 1. Qdrant semantic + hybrid search via PlaceEmbeddingService
        try {
            List<PlaceSearchResult> semanticSights = embeddingService.search(searchQuery, destination, k);
            Map<Long, DbPlaceMeta> metaById = loadDbMetaByIds(
                    semanticSights.stream().map(PlaceSearchResult::placeId).toList());
            for (PlaceSearchResult hit : semanticSights) {
                CandidatePlace cp = fromSearchResult(hit, metaById.get(hit.placeId()));
                if (isExcluded(cp, excluded, seenNames)) {
                    continue;
                }
                if (cp.isRestaurant()) {
                    if (foods.size() < restaurantTarget) {
                        foods.put(cp.placeId(), cp);
                        seenNames.add(normName(cp.name()));
                    }
                } else if (sights.size() < sightTarget) {
                    sights.put(cp.placeId(), cp);
                    seenNames.add(normName(cp.name()));
                }
            }

            if (foods.size() < restaurantTarget) {
                String foodQuery = "nhà hàng quán ăn ẩm thực đặc sản " + destination;
                List<PlaceSearchResult> semanticFoods = embeddingService.search(foodQuery, destination, restaurantTarget * 2);
                Map<Long, DbPlaceMeta> foodMeta = loadDbMetaByIds(
                        semanticFoods.stream().map(PlaceSearchResult::placeId).toList());
                for (PlaceSearchResult hit : semanticFoods) {
                    CandidatePlace cp = fromSearchResult(hit, foodMeta.get(hit.placeId()));
                    if (!isExcluded(cp, excluded, seenNames) && cp.isRestaurant() && foods.size() < restaurantTarget) {
                        foods.put(cp.placeId(), cp);
                        seenNames.add(normName(cp.name()));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Qdrant candidate search for '{}' failed ({}); falling back to MySQL + Places API",
                    destination, e.getMessage());
        }

        // 2. Supplement from MySQL places table (PLACE_DB & cached GOOGLE places) when Qdrant had fewer items
        if (sights.size() < sightTarget || foods.size() < restaurantTarget) {
            List<CandidatePlace> dbCandidates = queryDatabaseCandidates(destination, interestsOrQuery);
            for (CandidatePlace cp : dbCandidates) {
                if (isExcluded(cp, excluded, seenNames)) {
                    continue;
                }
                if (cp.isRestaurant()) {
                    if (foods.size() < restaurantTarget) {
                        foods.put(cp.placeId(), cp);
                        seenNames.add(normName(cp.name()));
                    }
                } else if (sights.size() < sightTarget) {
                    sights.put(cp.placeId(), cp);
                    seenNames.add(normName(cp.name()));
                }
            }
        }

        // 3. Combine with live Places API results (API-02) to enrich real-world places & coordinates
        try {
            String apiSightQuery = StringUtils.hasText(interestsOrQuery)
                    ? interestsOrQuery + " " + destination
                    : "điểm tham quan du lịch " + destination;
            List<PlaceSummary> apiSights = placeSearchClient.search(
                    new PlaceSearchForm(truncateQuery(apiSightQuery), "tourist_attraction", null, null, null, null));
            for (PlaceSummary ps : apiSights) {
                CandidatePlace cp = fromPlaceSummary(ps, destination, "ATTRACTION");
                if (!isExcluded(cp, excluded, seenNames) && sights.size() < sightTarget) {
                    sights.put(cp.placeId(), cp);
                    seenNames.add(normName(cp.name()));
                }
            }

            if (foods.size() < restaurantTarget) {
                List<PlaceSummary> apiFoods = placeSearchClient.search(
                        new PlaceSearchForm(truncateQuery("nhà hàng đặc sản " + destination), "restaurant", null, null, null, null));
                for (PlaceSummary ps : apiFoods) {
                    CandidatePlace cp = fromPlaceSummary(ps, destination, "RESTAURANT");
                    if (!isExcluded(cp, excluded, seenNames) && foods.size() < restaurantTarget) {
                        foods.put(cp.placeId(), cp);
                        seenNames.add(normName(cp.name()));
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Places API (API-02) enrichment skipped or failed for '{}': {}", destination, e.getMessage());
        }

        List<CandidatePlace> combined = new ArrayList<>(k);
        combined.addAll(sights.values());
        combined.addAll(foods.values());
        if (combined.size() > k) {
            combined = new ArrayList<>(combined.subList(0, k));
        }
        // Shuffle order just like common.py::retrieve so the fine-tuned model does not bias toward index 0
        Collections.shuffle(combined, new Random(shuffleSeed));
        return combined;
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
        Set<String> excluded = new HashSet<>(excludePlaceIds == null ? Set.of() : excludePlaceIds);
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
        if (near != null && destCenter != null && near.haversineKm(destCenter) > 70.0) {
            near = destCenter;
        }

        // 1. Live Places API (API-02) with proximity bias around `near`
        try {
            Double lat = near != null ? near.latitude() : (destCenter != null ? destCenter.latitude() : null);
            Double lng = near != null ? near.longitude() : (destCenter != null ? destCenter.longitude() : null);
            List<PlaceSummary> apiHits = placeSearchClient.search(
                    new PlaceSearchForm(truncateQuery(typeQuery), apiType, null, null, lat, lng));
            for (PlaceSummary ps : apiHits) {
                CandidatePlace cp = fromPlaceSummary(ps, destination, wantsRestaurant ? "RESTAURANT" : "ATTRACTION");
                if (!isExcluded(cp, excluded, seenNames)) {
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
                if (!isExcluded(cp, excluded, seenNames) && (wantsRestaurant == cp.isRestaurant())) {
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
                if (!isExcluded(cp, excluded, seenNames) && (wantsRestaurant == cp.isRestaurant())) {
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
                    && destCenter.haversineKm(new LatLng(lat, lng)) > 70.0;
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

    private static double distanceKmOrDefault(LatLng origin, CandidatePlace cp, double fallbackKm) {
        if (origin == null || cp.latitude() == null || cp.longitude() == null) {
            return fallbackKm;
        }
        return origin.haversineKm(new LatLng(cp.latitude(), cp.longitude()));
    }

    private List<CandidatePlace> queryDatabaseCandidates(String destination, String interestsOrQuery) {
        try {
            PlaceEmbeddingService.DetectedLocation loc = embeddingService.detectLocation(
                    destination + " " + (interestsOrQuery == null ? "" : interestsOrQuery), destination);
            List<String> provinces = loc.provinces().isEmpty() ? List.of(destination.trim()) : loc.provinces();
            String placeholders = String.join(",", Collections.nCopies(provinces.size(), "?"));
            String sql = """
                    SELECT google_place_id, name, province, place_type, address, description,
                           opening_hours, latitude, longitude, ticket_price, rating
                    FROM places
                    WHERE province IN (%s)
                    ORDER BY rating DESC, id ASC
                    LIMIT 80
                    """.formatted(placeholders);
            List<Map<String, Object>> rows = jdbc.queryForList(sql, provinces.toArray());
            if (rows.isEmpty()) {
                rows = jdbc.queryForList("""
                        SELECT google_place_id, name, province, place_type, address, description,
                               opening_hours, latitude, longitude, ticket_price, rating
                        FROM places
                        WHERE LOWER(province) LIKE LOWER(?) OR LOWER(address) LIKE LOWER(?) OR LOWER(name) LIKE LOWER(?)
                        ORDER BY rating DESC, id ASC
                        LIMIT 60
                        """,
                        "%" + destination.trim() + "%",
                        "%" + destination.trim() + "%",
                        "%" + destination.trim() + "%");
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
            if (list.size() < 20) {
                list.addAll(queryBundledPlaces(destination, provinces, queryWords));
            }
            return list;
        } catch (Exception e) {
            log.debug("MySQL candidate lookup failed: {}", e.getMessage());
            return queryBundledPlaces(destination, List.of(destination.trim()), tokenize(interestsOrQuery));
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
                    String desc = n.path("summary").asText(null);
                    String openTime = n.path("open_time").asText(null);
                    String closeTime = n.path("close_time").asText(null);
                    String openHours = (StringUtils.hasText(openTime) && StringUtils.hasText(closeTime))
                            ? openTime + "-" + closeTime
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
                            null,
                            null,
                            BigDecimal.ZERO,
                            new BigDecimal("4.5")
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
                    SELECT id, google_place_id, opening_hours, latitude, longitude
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
                        asDouble(r.get("longitude"))
                ));
            }
            return map;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static CandidatePlace fromSearchResult(PlaceSearchResult hit, DbPlaceMeta meta) {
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

    private static boolean isExcluded(CandidatePlace cp, Set<String> excludedIds, Set<String> seenNames) {
        if (cp == null || !StringUtils.hasText(cp.placeId()) || !StringUtils.hasText(cp.name())) {
            return true;
        }
        if (excludedIds.contains(cp.placeId())) {
            return true;
        }
        return seenNames.contains(normName(cp.name()));
    }

    private static String normName(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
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

    private record DbPlaceMeta(String googlePlaceId, String openingHours, Double latitude, Double longitude) { }
}

