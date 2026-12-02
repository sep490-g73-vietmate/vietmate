package com.vietmate.place.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Tripadvisor Terra API client ({@code https://terra.tripadvisor.com}) for enriching Vietnam places
 * with real-time open/closed status, structured weekday opening hours, ratings, review counts and price levels.
 * Includes a 24-hour LRU cache (500 entries) to preserve free-tier quota (1,000 calls/month on Discover plan).
 */
@Component
public class TripadvisorTerraClient {

    private static final Logger log = LoggerFactory.getLogger(TripadvisorTerraClient.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_CACHE_ENTRIES = 500;
    private static final long CACHE_TTL_MS = Duration.ofHours(24).toMillis();

    public record TerraPlaceDetail(
            long locationId,
            String name,
            String address,
            LatLng location,
            String businessStatus,
            List<OpeningPeriod> openingPeriods,
            String openingHoursSummary,
            Double rating,
            Integer reviewCount,
            String priceLevel,
            String phone,
            String tripadvisorUrl) {

        public PlaceInfo toPlaceInfo() {
            return new PlaceInfo(
                    "TA-" + locationId,
                    name,
                    address,
                    location,
                    businessStatus,
                    openingPeriods);
        }
    }

    private final RestClient restClient;
    private final String apiKey;
    private final String baseUrl;
    private final boolean enrichPlaces;

    private final Map<String, CacheEntry<Optional<TerraPlaceDetail>>> lookupCache =
            Collections.synchronizedMap(new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CacheEntry<Optional<TerraPlaceDetail>>> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    private final Map<Long, CacheEntry<Optional<TerraPlaceDetail>>> detailCache =
            Collections.synchronizedMap(new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, CacheEntry<Optional<TerraPlaceDetail>>> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    @Autowired
    public TripadvisorTerraClient(
            @Value("${vietmate.tripadvisor.api-key:}") String apiKey,
            @Value("${vietmate.tripadvisor.base-url:https://terra.tripadvisor.com}") String baseUrl,
            @Value("${vietmate.tripadvisor.enrich-places:true}") boolean enrichPlaces) {
        this(buildDefaultRestClient(), apiKey, baseUrl, enrichPlaces);
    }

    public TripadvisorTerraClient(RestClient restClient, String apiKey, String baseUrl, boolean enrichPlaces) {
        this.restClient = restClient;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = (baseUrl == null || baseUrl.isBlank())
                ? "https://terra.tripadvisor.com"
                : baseUrl.trim().replaceAll("/+$", "");
        this.enrichPlaces = enrichPlaces;
    }

    private static RestClient buildDefaultRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(6));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    public boolean isEnrichPlacesEnabled() {
        return isConfigured() && enrichPlaces;
    }

    /**
     * Searches Tripadvisor Terra catalog for matching places in Vietnam.
     */
    @SuppressWarnings("unchecked")
    public List<TerraPlaceDetail> searchLocations(String query, String geoName) {
        if (!isConfigured() || query == null || query.isBlank()) {
            return List.of();
        }
        // Terra finds nothing for Vietnamese marks ("Đà Nẵng", "Phở 29"), only for the plain spelling
        UriComponentsBuilder ub = UriComponentsBuilder.fromUriString(baseUrl + "/api/catalog/locations/search")
                .queryParam("version", 1)
                .queryParam("query", fold(query));
        if (geoName != null && !geoName.isBlank()) {
            ub.queryParam("geo_name", fold(geoName));
        }
        URI uri = ub.build().encode().toUri();
        try {
            String raw = restClient.get()
                    .uri(uri)
                    .header("X-API-Key", apiKey)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return List.of();
            }
            Map<String, Object> root = MAPPER.readValue(raw, new TypeReference<Map<String, Object>>() {
            });
            Object dataObj = root.get("data");
            if (!(dataObj instanceof List<?> items)) {
                return List.of();
            }
            List<TerraPlaceDetail> results = new ArrayList<>();
            for (Object item : items) {
                if (!(item instanceof Map<?, ?> itemMap)) {
                    continue;
                }
                Object locObj = itemMap.get("location") instanceof Map<?, ?> ? itemMap.get("location") : itemMap;
                if (locObj instanceof Map<?, ?> locMap) {
                    TerraPlaceDetail detail = parseLocationMap((Map<String, Object>) locMap);
                    if (detail != null) {
                        results.add(detail);
                    }
                }
            }
            return results;
        } catch (Exception e) {
            log.warn("Tripadvisor Terra search failed for '{}': {}", query, e.getMessage());
            return List.of();
        }
    }

    /**
     * Fetches full location details (including live open/closed status & weekday opening hours) from Terra API.
     */
    @SuppressWarnings("unchecked")
    public Optional<TerraPlaceDetail> getLocationDetail(long locationId) {
        if (!isConfigured() || locationId <= 0) {
            return Optional.empty();
        }
        CacheEntry<Optional<TerraPlaceDetail>> cached = detailCache.get(locationId);
        if (cached != null && !cached.expired()) {
            return cached.value;
        }
        URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/api/locations/" + locationId)
                .queryParam("version", 1)
                .build().encode().toUri();
        try {
            String raw = restClient.get()
                    .uri(uri)
                    .header("X-API-Key", apiKey)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            Map<String, Object> map = MAPPER.readValue(raw, new TypeReference<Map<String, Object>>() {
            });
            Optional<TerraPlaceDetail> parsed = Optional.ofNullable(parseLocationMap(map));
            detailCache.put(locationId, new CacheEntry<>(parsed, System.currentTimeMillis() + CACHE_TTL_MS));
            return parsed;
        } catch (Exception e) {
            log.warn("Tripadvisor Terra detail failed for id={}: {}", locationId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Finds the best matching location for (query, cityHint) and fetches its full details (status + opening hours),
     * cached for 24 hours.
     */
    public Optional<TerraPlaceDetail> lookupBestMatch(String query, String cityHint) {
        if (!isConfigured() || query == null || query.isBlank()) {
            return Optional.empty();
        }
        String cacheKey = (query.trim().toLowerCase(Locale.ROOT)) + "|"
                + (cityHint == null ? "" : cityHint.trim().toLowerCase(Locale.ROOT));
        CacheEntry<Optional<TerraPlaceDetail>> cached = lookupCache.get(cacheKey);
        if (cached != null && !cached.expired()) {
            return cached.value;
        }

        List<TerraPlaceDetail> hits = searchLocations(query, cityHint);
        Optional<TerraPlaceDetail> result = Optional.empty();
        // only a hit whose name really is the place: "Dinh Bao Dai" must not take the hours of
        // "RedDoorz Premium near Dinh III Bao Dai"
        Optional<TerraPlaceDetail> match = hits.stream().filter(h -> sameName(query, h.name())).findFirst();
        if (match.isPresent()) {
            TerraPlaceDetail best = match.get();
            // the detail call has no "overall_rating" (only "traveler_ratings"), so keep the rating of the search hit
            result = getLocationDetail(best.locationId())
                    .map(d -> d.rating() != null ? d : new TerraPlaceDetail(d.locationId(), d.name(), d.address(),
                            d.location(), d.businessStatus(), d.openingPeriods(), d.openingHoursSummary(),
                            best.rating(), best.reviewCount(), d.priceLevel() != null ? d.priceLevel() : best.priceLevel(),
                            d.phone(), d.tripadvisorUrl()))
                    .or(() -> Optional.of(best));
        }
        lookupCache.put(cacheKey, new CacheEntry<>(result, System.currentTimeMillis() + CACHE_TTL_MS));
        return result;
    }

    private static final java.util.Set<String> GENERIC_WORDS = java.util.Set.of(
            "hotel", "homestay", "hostel", "resort", "villa", "restaurant", "cafe", "coffee", "bar",
            "nha", "hang", "quan", "khach", "san", "the", "and", "an");

    /** Plain spelling without Vietnamese marks ("Đà Nẵng" → "Da Nang"). */
    static String fold(String s) {
        if (s == null) {
            return "";
        }
        String n = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd').replace('Đ', 'D');
    }

    private static java.util.Set<String> words(String s) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String w : fold(s).toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (!w.isEmpty() && !GENERIC_WORDS.contains(w)) {
                out.add(w);
            }
        }
        return out;
    }

    /** The Tripadvisor name is the same place: at least half of all distinct words are shared. */
    static boolean sameName(String query, String hitName) {
        java.util.Set<String> q = words(query);
        java.util.Set<String> h = words(hitName);
        if (q.isEmpty() || h.isEmpty()) {
            return false;
        }
        java.util.Set<String> common = new java.util.HashSet<>(q);
        common.retainAll(h);
        java.util.Set<String> all = new java.util.HashSet<>(q);
        all.addAll(h);
        return common.size() * 2 >= all.size();
    }

    @SuppressWarnings("unchecked")
    static TerraPlaceDetail parseLocationMap(Map<String, Object> map) {
        if (map == null || !(map.get("id") instanceof Number idNum)) {
            return null;
        }
        long id = idNum.longValue();
        String name = extractPrimaryName(map.get("names"));
        String address = extractAddress(map.get("addresses"));
        LatLng latLng = extractCoordinates(map.get("coordinates"));
        String status = extractBusinessStatus(map.get("status"));
        List<OpeningPeriod> periods = extractOpeningPeriods(map.get("opening_hours"));
        String hoursSummary = summarizeOpeningPeriods(periods);

        Double rating = null;
        Integer reviewCount = null;
        if (map.get("overall_rating") instanceof Map<?, ?> rMap) {
            if (rMap.get("rating") instanceof Number n) {
                rating = n.doubleValue();
            }
            if (rMap.get("count") instanceof Number c) {
                reviewCount = c.intValue();
            }
        }

        String priceLevel = null;
        if (map.get("price_level") != null) {
            priceLevel = map.get("price_level").toString().trim();
        } else if (map.get("price_range") != null) {
            priceLevel = map.get("price_range").toString().trim();
        }

        String phone = null;
        if (map.get("phone_numbers") instanceof List<?> phones && !phones.isEmpty()
                && phones.get(0) instanceof Map<?, ?> pMap && pMap.get("value") != null) {
            phone = pMap.get("value").toString().trim();
        }

        String taUrl = null;
        if (map.get("urls") instanceof Map<?, ?> urls
                && urls.get("tripadvisor") instanceof Map<?, ?> ta
                && ta.get("main") != null) {
            taUrl = ta.get("main").toString().trim();
        }

        return new TerraPlaceDetail(
                id, name, address, latLng, status, periods, hoursSummary,
                rating, reviewCount, priceLevel, phone, taUrl);
    }

    private static String extractPrimaryName(Object namesObj) {
        if (!(namesObj instanceof List<?> list) || list.isEmpty()) {
            return "";
        }
        String fallback = "";
        for (Object o : list) {
            if (o instanceof Map<?, ?> m && m.get("value") != null) {
                String val = m.get("value").toString().trim();
                if (fallback.isEmpty()) {
                    fallback = val;
                }
                if (Boolean.TRUE.equals(m.get("primary")) || "vi".equalsIgnoreCase(String.valueOf(m.get("language")))) {
                    return val;
                }
            }
        }
        return fallback;
    }

    private static String extractAddress(Object addrObj) {
        if (!(addrObj instanceof List<?> list) || list.isEmpty()) {
            return "";
        }
        if (list.get(0) instanceof Map<?, ?> m) {
            if (m.get("formatted") != null && !m.get("formatted").toString().isBlank()) {
                return m.get("formatted").toString().trim();
            }
            String street = m.get("street_address") != null ? m.get("street_address").toString().trim() : "";
            String city = m.get("city") != null ? m.get("city").toString().trim() : "";
            if (!street.isEmpty() && !city.isEmpty()) {
                return street + ", " + city;
            }
            return !street.isEmpty() ? street : city;
        }
        return "";
    }

    private static LatLng extractCoordinates(Object coordObj) {
        if (coordObj instanceof Map<?, ?> m
                && m.get("latitude") instanceof Number lat
                && m.get("longitude") instanceof Number lng) {
            return new LatLng(lat.doubleValue(), lng.doubleValue());
        }
        return null;
    }

    private static String extractBusinessStatus(Object statusObj) {
        if (!(statusObj instanceof Map<?, ?> m) || m.get("value") == null) {
            return null;
        }
        String raw = m.get("value").toString().trim().toUpperCase(Locale.ROOT);
        if (raw.contains("PERMANENT") || raw.equals("CLOSED")) {
            return "CLOSED_PERMANENTLY";
        }
        if (raw.contains("TEMP")) {
            return "CLOSED_TEMPORARILY";
        }
        if (raw.contains("OPEN")) {
            return "OPERATIONAL";
        }
        return null;
    }

    private static List<OpeningPeriod> extractOpeningPeriods(Object hoursObj) {
        if (!(hoursObj instanceof Map<?, ?> hMap) || !(hMap.get("periods") instanceof List<?> rawPeriods)) {
            return List.of();
        }
        List<OpeningPeriod> periods = new ArrayList<>();
        for (Object item : rawPeriods) {
            if (!(item instanceof Map<?, ?> pMap)) {
                continue;
            }
            DayOfWeek dow = parseDayOfWeek(pMap.get("day_of_week"));
            LocalTime open = parseTime(pMap.get("opens"));
            LocalTime close = parseTime(pMap.get("closes"));
            if (dow != null && open != null && close != null) {
                DayOfWeek closeDay = close.isBefore(open) ? dow.plus(1) : dow;
                periods.add(new OpeningPeriod(dow, open, closeDay, close));
            }
        }
        return periods;
    }

    private static DayOfWeek parseDayOfWeek(Object v) {
        if (v == null) {
            return null;
        }
        try {
            return DayOfWeek.valueOf(v.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static LocalTime parseTime(Object v) {
        if (v == null) {
            return null;
        }
        String s = v.toString().trim();
        if ("24:00".equals(s)) {
            return LocalTime.of(23, 59);
        }
        try {
            return LocalTime.parse(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String summarizeOpeningPeriods(List<OpeningPeriod> periods) {
        if (periods == null || periods.isEmpty()) {
            return "";
        }
        OpeningPeriod first = periods.get(0);
        return first.openTime() + "–" + first.closeTime();
    }

    private record CacheEntry<T>(T value, long expiresAtMs) {
        boolean expired() {
            return System.currentTimeMillis() > expiresAtMs;
        }
    }
}
