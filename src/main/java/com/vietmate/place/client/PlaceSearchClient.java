package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Geoapify Places / Geocoding & Place Details client (API-02 Text Search, API-03 Place Details, UC031, SCR-14).
 * Uses {@code https://api.geoapify.com/v1/geocode/search} for text search and
 * {@code https://api.geoapify.com/v2/place-details} for place details.
 */
@Component
public class PlaceSearchClient {

    static final String SEARCH_URL = "https://api.geoapify.com/v1/geocode/search";
    static final String DETAILS_URL = "https://api.geoapify.com/v2/place-details";
    static final String PLACES_URL = "https://api.geoapify.com/v2/places";
    static final int MAX_RESULTS = 10;
    static final int CATEGORY_RESULTS = 8;
    private static final int MAX_CACHE = 500;

    private static final Map<String, String> TYPE_QUERY_HINTS = Map.of(
            "tourist_attraction", "điểm tham quan du lịch",
            "restaurant", "nhà hàng quán ăn",
            "cafe", "quán cà phê",
            "lodging", "khách sạn homestay",
            "museum", "bảo tàng",
            "park", "công viên",
            "shopping_mall", "trung tâm thương mại chợ"
    );

    private static final Map<String, String> CATEGORY_LABELS = Map.ofEntries(
            Map.entry("catering.cafe", "Quán cà phê"),
            Map.entry("catering.restaurant", "Nhà hàng"),
            Map.entry("catering.fast_food", "Quán ăn"),
            Map.entry("tourism.attraction", "Điểm tham quan"),
            Map.entry("tourism.sights", "Điểm tham quan"),
            Map.entry("accommodation.hotel", "Khách sạn"),
            Map.entry("accommodation.guest_house", "Nhà nghỉ / Homestay"),
            Map.entry("accommodation", "Nơi lưu trú"),
            Map.entry("entertainment.museum", "Bảo tàng"),
            Map.entry("leisure.park", "Công viên"),
            Map.entry("commercial.shopping_mall", "Trung tâm mua sắm"),
            Map.entry("commercial.marketplace", "Chợ / Mua sắm")
    );

    private final RestClient restClient;
    private final MapsProperties properties;
    private final Map<String, PlaceSummary> recentSummaries = new ConcurrentHashMap<>();

    public PlaceSearchClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Text search with the filters of the form via Geoapify Geocoding API (API-02).
     *
     * @throws MapsApiException when the key is missing or Geoapify returns an error
     */
    public List<PlaceSummary> search(PlaceSearchForm form) {
        requireKey();
        List<PlaceSummary> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // DEF-16: "quán cà phê Đà Lạt" = category + area -> places of that category inside the area first.
        CategoryQuery categoryQuery = categoryQuery(form.q(), form.type());
        if (categoryQuery != null) {
            try {
                addAll(results, seen, categorySearch(categoryQuery, form), form);
            } catch (RestClientException | MapsApiException e) {
                // the plain text search below still answers
            }
        }
        try {
            addAll(results, seen, textSearch(form), form);
        } catch (MapsApiException e) {
            if (results.isEmpty()) {
                throw e;
            }
        }
        return results.size() > MAX_RESULTS ? List.copyOf(results.subList(0, MAX_RESULTS)) : results;
    }

    private void addAll(List<PlaceSummary> results, Set<String> seen, List<PlaceSummary> found, PlaceSearchForm form) {
        for (PlaceSummary summary : found) {
            if (form.minRating() != null && form.minRating() > 0 && summary.rating() != null
                    && summary.rating() < form.minRating()) {
                continue;
            }
            String key = summary.placeId() != null ? summary.placeId() : summary.name();
            if (key == null || !seen.add(key)) {
                continue;
            }
            if (summary.placeId() != null && recentSummaries.size() < MAX_CACHE) {
                recentSummaries.put(summary.placeId(), summary);
            }
            results.add(summary);
        }
    }

    /** What a category query asks for: Geoapify categories and the area words left over (may be blank). */
    record CategoryQuery(String categories, String area) {
    }

    /** Category words of a query, longest first ("quán cà phê" before "cà phê"); matched as whole words. */
    private static final List<Map.Entry<String, String>> CATEGORY_WORDS = List.of(
            Map.entry("trung tâm thương mại", "commercial.shopping_mall"),
            Map.entry("danh lam thắng cảnh", "tourism.sights"),
            Map.entry("điểm tham quan", "tourism.attraction,tourism.sights"),
            Map.entry("quán cà phê", "catering.cafe"),
            Map.entry("cà phê", "catering.cafe"),
            Map.entry("cafe", "catering.cafe"),
            Map.entry("coffee", "catering.cafe"),
            Map.entry("nhà hàng", "catering.restaurant"),
            Map.entry("quán ăn", "catering.restaurant,catering.fast_food"),
            Map.entry("ẩm thực", "catering.restaurant"),
            Map.entry("khách sạn", "accommodation.hotel"),
            Map.entry("nhà nghỉ", "accommodation.guest_house"),
            Map.entry("homestay", "accommodation.guest_house,accommodation.hostel"),
            Map.entry("resort", "accommodation"),
            Map.entry("lưu trú", "accommodation"),
            Map.entry("bảo tàng", "entertainment.museum"),
            Map.entry("công viên", "leisure.park"),
            Map.entry("chợ đêm", "commercial.marketplace"),
            Map.entry("mua sắm", "commercial.shopping_mall,commercial.marketplace"),
            Map.entry("chợ", "commercial.marketplace"),
            Map.entry("bãi biển", "beach"),
            Map.entry("tham quan", "tourism.attraction,tourism.sights"));

    /** Categories of the type filter of the search form (PlaceSearchForm.TYPES). */
    private static final Map<String, String> TYPE_CATEGORIES = Map.of(
            "tourist_attraction", "tourism.attraction,tourism.sights",
            "restaurant", "catering.restaurant,catering.fast_food",
            "cafe", "catering.cafe",
            "lodging", "accommodation",
            "museum", "entertainment.museum",
            "park", "leisure.park",
            "shopping_mall", "commercial.shopping_mall,commercial.marketplace");

    /** Words that only qualify the request and are not part of an area name. */
    private static final Set<String> FILLER_WORDS = Set.of("quán", "các", "những", "ở", "tại", "gần", "đẹp", "ngon", "nổi",
            "tiếng", "rẻ", "đặc", "sản", "du", "lịch", "địa", "điểm", "tốt", "nhất", "top", "view", "khu", "vực", "thành",
            "phố", "tp", "và", "cho", "của", "trong", "hay", "có");

    /** Geocoding result types accepted as the area of a category search. */
    private static final Set<String> AREA_TYPES = Set.of("city", "county", "state", "district", "suburb", "village", "postcode");

    static CategoryQuery categoryQuery(String q, String type) {
        Set<String> categories = new LinkedHashSet<>();
        String rest = " " + (q == null ? "" : q.toLowerCase(Locale.ROOT).replaceAll("[,.;:!?()]", " ").replaceAll("\\s+", " ").trim()) + " ";
        for (Map.Entry<String, String> word : CATEGORY_WORDS) {
            String w = " " + word.getKey() + " ";
            if (rest.contains(w)) {
                categories.addAll(List.of(word.getValue().split(",")));
                rest = rest.replace(w, " ");
            }
        }
        if (type != null && TYPE_CATEGORIES.containsKey(type)) {
            categories.addAll(List.of(TYPE_CATEGORIES.get(type).split(",")));
        }
        if (categories.isEmpty()) {
            return null;
        }
        String area = Arrays.stream(rest.trim().split(" "))
                .filter(t -> !t.isBlank() && !FILLER_WORDS.contains(t))
                .collect(Collectors.joining(" "));
        return new CategoryQuery(String.join(",", categories), area);
    }

    /** Places of the categories inside the named area, or around the user's position when no area is named. */
    private List<PlaceSummary> categorySearch(CategoryQuery query, PlaceSearchForm form) {
        String filter;
        String bias;
        if (!query.area().isBlank()) {
            GeocodeItem area = geocodeArea(query.area());
            if (area == null) {
                return List.of();
            }
            Bbox b = area.bbox();
            filter = b != null && b.lon1() != null && b.lat1() != null && b.lon2() != null && b.lat2() != null
                    ? "rect:" + b.lon1() + "," + b.lat1() + "," + b.lon2() + "," + b.lat2()
                    : "circle:" + area.lon() + "," + area.lat() + "," + ("state".equals(area.resultType()) ? 40000 : 15000);
            bias = "proximity:" + area.lon() + "," + area.lat();
        } else if (form.near() != null) {
            filter = "circle:" + form.near().longitude() + "," + form.near().latitude() + ",5000";
            bias = "proximity:" + form.near().longitude() + "," + form.near().latitude();
        } else {
            return List.of();
        }
        URI uri = UriComponentsBuilder.fromUriString(PLACES_URL)
                .queryParam("categories", query.categories())
                .queryParam("filter", filter)
                .queryParam("bias", bias)
                .queryParam("limit", CATEGORY_RESULTS)
                .queryParam("lang", "vi")
                .queryParam("apiKey", properties.apiKey())
                .build().encode().toUri();
        FeatureCollection fc = restClient.get().uri(uri).retrieve().body(FeatureCollection.class);
        if (fc == null || fc.features() == null) {
            return List.of();
        }
        List<PlaceSummary> out = new ArrayList<>();
        for (Feature f : fc.features()) {
            FeatureProps p = f.properties();
            if (p == null || p.name() == null || p.name().isBlank()) {
                continue;   // unnamed shops are no use as a suggestion
            }
            String shown = displayName(p.name(), p.datasource() == null ? null : p.datasource().raw());
            if (shown == null) {
                continue;   // only a Korean / Chinese / Japanese ... name, no Vietnamese or Latin one
            }
            out.add(new PlaceSummary(
                    p.placeId(),
                    shown,
                    firstNonBlank(p.formatted(), p.addressLine2(), ""),
                    extractLocation(p, f.geometry()),
                    p.rating(),
                    p.ratingCount(),
                    labelOf(p.categories(), form.type()),
                    p.openNow(),
                    osmStatus(p.name(), p.datasource() == null ? null : p.datasource().raw()),
                    tag(p.datasource() == null ? null : p.datasource().raw(), "opening_hours")));
        }
        return out;
    }

    /** First geocoding hit of the area words when it is an area (city, district, province …), else null. */
    private GeocodeItem geocodeArea(String area) {
        URI uri = UriComponentsBuilder.fromUriString(SEARCH_URL)
                .queryParam("text", area)
                .queryParam("lang", "vi")
                .queryParam("filter", "countrycode:vn")
                .queryParam("limit", 1)
                .queryParam("format", "json")
                .queryParam("apiKey", properties.apiKey())
                .build().encode().toUri();
        GeocodeResponse r = restClient.get().uri(uri).retrieve().body(GeocodeResponse.class);
        if (r == null || r.results() == null || r.results().isEmpty()) {
            return null;
        }
        GeocodeItem first = r.results().get(0);
        return first.lat() != null && first.lon() != null && AREA_TYPES.contains(first.resultType()) ? first : null;
    }

    /** The most specific category that has a label ("catering.cafe" before "catering"). */
    private static String labelOf(List<String> categories, String fallbackType) {
        if (categories != null) {
            return categories.stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .filter(c -> CATEGORY_LABELS.keySet().stream().anyMatch(c::startsWith))
                    .findFirst()
                    .map(c -> mapCategoryLabel(c, fallbackType))
                    .orElse(mapCategoryLabel(null, fallbackType));
        }
        return mapCategoryLabel(null, fallbackType);
    }

    /** Plain text search via Geoapify Geocoding (API-02); finds a place by its name. */
    private List<PlaceSummary> textSearch(PlaceSearchForm form) {
        String queryText = buildQueryText(form);
        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromUriString(SEARCH_URL)
                .queryParam("text", queryText)
                .queryParam("lang", "vi")
                .queryParam("filter", "countrycode:vn")
                .queryParam("limit", MAX_RESULTS)
                .queryParam("format", "json")
                .queryParam("apiKey", properties.apiKey());
        LatLng near = form.near();
        if (near != null) {
            uriBuilder.queryParam("bias", "proximity:" + near.longitude() + "," + near.latitude());
        }
        URI uri = uriBuilder.build().encode().toUri();

        GeocodeResponse response;
        try {
            response = restClient.get().uri(uri)
                    .retrieve()
                    .body(GeocodeResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Places search failed: " + e.getMessage(), e);
        }
        if (response == null || response.results() == null) {
            return List.of();
        }
        List<PlaceSummary> summaries = new ArrayList<>();
        for (GeocodeItem item : response.results()) {
            if (item.name() != null && !item.name().isBlank() && readableName(item.name()) == null) {
                continue;   // a name only in a foreign script cannot be read by the users
            }
            PlaceSummary s = toSummary(item, form.type());
            if (s.name() != null && !isLatin(s.name())) {
                String clean = readableName(s.name());
                s = new PlaceSummary(s.placeId(), clean, s.address(), s.location(), s.rating(), s.ratingCount(),
                        s.type(), s.openNow(), s.businessStatus());
            }
            summaries.add(s);
        }
        return summaries;
    }

    /**
     * Details of one place via Geoapify Place Details API (API-03).
     *
     * @return empty when Geoapify does not know this place id
     * @throws MapsApiException when the key is missing or Geoapify returns another error
     */
    public Optional<PlaceDetail> details(String placeId) {
        requireKey();
        URI uri = UriComponentsBuilder.fromUriString(DETAILS_URL)
                .queryParam("id", placeId)
                .queryParam("lang", "vi")
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        FeatureCollection fc;
        try {
            fc = restClient.get().uri(uri)
                    .retrieve()
                    .body(FeatureCollection.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND || e.getStatusCode() == HttpStatus.BAD_REQUEST) {
                return fallbackFromCache(placeId);
            }
            throw new MapsApiException("Geoapify Place details failed: " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Place details failed: " + e.getMessage(), e);
        }
        if (fc == null || fc.features() == null || fc.features().isEmpty()) {
            return fallbackFromCache(placeId);
        }
        Feature feature = fc.features().get(0);
        FeatureProps p = feature.properties();
        if (p == null) {
            return fallbackFromCache(placeId);
        }
        String id = p.placeId() != null ? p.placeId() : placeId;
        String name = firstNonBlank(displayName(p.name(), p.datasource() == null ? null : p.datasource().raw()),
                readableName(p.addressLine1()), "Địa điểm");
        String address = firstNonBlank(p.formatted(), p.addressLine2(), "");
        LatLng loc = extractLocation(p, feature.geometry());
        String type = mapCategoryLabel(p.categories() != null && !p.categories().isEmpty() ? p.categories().get(0) : p.category(), null);
        String phone = p.contact() != null ? p.contact().phone() : p.phone();
        String website = p.website() != null ? p.website() : (p.contact() != null ? p.contact().website() : null);
        String summary = p.wikiAndMedia() != null ? p.wikiAndMedia().description() : p.description();
        List<String> hours = p.openingHours() != null && !p.openingHours().isBlank()
                ? List.of(p.openingHours())
                : List.of();
        String osmMapUri = loc != null
                ? "https://www.openstreetmap.org/?mlat=" + loc.latitude() + "&mlon=" + loc.longitude() + "#map=17/" + loc.latitude() + "/" + loc.longitude()
                : "https://www.openstreetmap.org/search?query=" + URLEncoder.encode(name, StandardCharsets.UTF_8);

        return Optional.of(new PlaceDetail(
                id,
                name,
                address,
                loc,
                p.rating(),
                p.ratingCount(),
                type,
                p.openNow(),
                "OPERATIONAL",
                phone,
                website,
                osmMapUri,
                null,
                summary,
                hours
        ));
    }

    private Optional<PlaceDetail> fallbackFromCache(String placeId) {
        PlaceSummary cached = recentSummaries.get(placeId);
        if (cached == null) {
            return Optional.empty();
        }
        String osmMapUri = cached.location() != null
                ? "https://www.openstreetmap.org/?mlat=" + cached.location().latitude() + "&mlon=" + cached.location().longitude() + "#map=17/" + cached.location().latitude() + "/" + cached.location().longitude()
                : null;
        return Optional.of(new PlaceDetail(
                cached.placeId(),
                cached.name(),
                cached.address(),
                cached.location(),
                cached.rating(),
                cached.ratingCount(),
                cached.type(),
                cached.openNow(),
                cached.businessStatus(),
                null,
                null,
                osmMapUri,
                null,
                null,
                List.of()
        ));
    }

    private void requireKey() {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
    }

    private static String buildQueryText(PlaceSearchForm form) {
        String q = form.q();
        if (form.type() != null && TYPE_QUERY_HINTS.containsKey(form.type())) {
            String hint = TYPE_QUERY_HINTS.get(form.type());
            if (!q.toLowerCase().contains(hint.split(" ")[0])) {
                return hint + " " + q;
            }
        }
        return q;
    }

    static PlaceSummary toSummary(GeocodeItem item, String requestedType) {
        LatLng loc = (item.lat() == null || item.lon() == null) ? null : new LatLng(item.lat(), item.lon());
        String name = firstNonBlank(item.name(), item.addressLine1(), item.formatted());
        String id = firstNonBlank(item.placeId(), name, "place");
        String type = mapCategoryLabel(item.category(), requestedType);
        Double rating = item.rating();   // DEF-27: no rating is shown when Geoapify has none (never invented)
        return new PlaceSummary(
                id,
                name,
                item.formatted(),
                loc,
                rating,
                item.ratingCount(),
                type,
                item.openNow(),
                item.businessStatus() != null ? item.businessStatus() : "OPERATIONAL"
        );
    }

    private static LatLng extractLocation(FeatureProps p, Geometry g) {
        if (p.lat() != null && p.lon() != null) {
            return new LatLng(p.lat(), p.lon());
        }
        return g == null ? null : firstPoint(g.coordinates());
    }

    /**
     * Geoapify sends a Point as [lon, lat] but a building or park as a Polygon ([[[lon, lat], …]]):
     * the first longitude / latitude pair found is used.
     */
    static LatLng firstPoint(Object coordinates) {
        if (!(coordinates instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        if (list.get(0) instanceof List<?>) {
            return firstPoint(list.get(0));
        }
        if (list.size() >= 2 && list.get(0) instanceof Number lon && list.get(1) instanceof Number lat) {
            return new LatLng(lat.doubleValue(), lon.doubleValue());
        }
        return null;
    }

    private static String mapCategoryLabel(String category, String fallbackType) {
        if (category != null && !category.isBlank()) {
            if (CATEGORY_LABELS.containsKey(category)) {
                return CATEGORY_LABELS.get(category);
            }
            for (Map.Entry<String, String> entry : CATEGORY_LABELS.entrySet()) {
                if (category.startsWith(entry.getKey())) {
                    return entry.getValue();
                }
            }
        }
        if (fallbackType != null && CATEGORY_LABELS.containsKey(fallbackType)) {
            return CATEGORY_LABELS.get(fallbackType);
        }
        return switch (fallbackType == null ? "" : fallbackType) {
            case "tourist_attraction" -> "Điểm tham quan";
            case "restaurant" -> "Nhà hàng";
            case "cafe" -> "Quán cà phê";
            case "lodging" -> "Nơi lưu trú";
            case "museum" -> "Bảo tàng";
            case "park" -> "Công viên";
            case "shopping_mall" -> "Trung tâm mua sắm";
            default -> "Địa điểm";
        };
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeocodeResponse(List<GeocodeItem> results) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeocodeItem(
            @JsonProperty("place_id") String placeId,
            String name,
            @JsonProperty("address_line1") String addressLine1,
            String formatted,
            Double lat,
            Double lon,
            String category,
            Double rating,
            Integer ratingCount,
            Boolean openNow,
            String businessStatus,
            Rank rank,
            @JsonProperty("result_type") String resultType,
            Bbox bbox
    ) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Bbox(Double lon1, Double lat1, Double lon2, Double lat2) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Rank(Double importance, Double popularity) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FeatureCollection(List<Feature> features) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Feature(FeatureProps properties, Geometry geometry) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FeatureProps(
            @JsonProperty("place_id") String placeId,
            String name,
            @JsonProperty("address_line1") String addressLine1,
            @JsonProperty("address_line2") String addressLine2,
            String formatted,
            Double lat,
            Double lon,
            String category,
            List<String> categories,
            @JsonProperty("opening_hours") String openingHours,
            Contact contact,
            String phone,
            String website,
            @JsonProperty("wiki_and_media") WikiMedia wikiAndMedia,
            String description,
            Double rating,
            Integer ratingCount,
            Boolean openNow,
            Datasource datasource
    ) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Datasource(Map<String, Object> raw) { }

    private static final java.util.regex.Pattern FOREIGN_SCRIPT = java.util.regex.Pattern.compile(
            "[\\p{IsHangul}\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsCyrillic}\\p{IsThai}\\p{IsArabic}]");
    private static final List<String> FALLBACK_NAME_TAGS = List.of("name:en", "int_name", "alt_name", "official_name");

    /** True when the text has no Korean, Chinese, Japanese, Cyrillic, Thai or Arabic letters. */
    public static boolean isLatin(String text) {
        return text != null && !FOREIGN_SCRIPT.matcher(text).find();
    }

    /**
     * The Latin part of a mixed name: "XÓM MỚI GARDEN ĐÀ NẴNG (씀모이가든 다낭)" gives "XÓM MỚI GARDEN ĐÀ NẴNG".
     * Brackets and words holding foreign letters are dropped; null when fewer than 3 Latin letters remain.
     */
    public static String readableName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        if (isLatin(name)) {
            return name.trim();
        }
        java.util.regex.Matcher br = java.util.regex.Pattern.compile("[(\\[（【][^)\\]）】]*[)\\]）】]").matcher(name);
        StringBuilder sb = new StringBuilder();
        while (br.find()) {
            br.appendReplacement(sb, isLatin(br.group()) ? java.util.regex.Matcher.quoteReplacement(br.group()) : " ");
        }
        br.appendTail(sb);
        String kept = Arrays.stream(sb.toString().split("\\s+"))
                .filter(w -> !w.isBlank() && isLatin(w))
                .collect(Collectors.joining(" "))
                .replaceAll("^[\\s\\-–—|,.:/]+|[\\s\\-–—|,.:/]+$", "");
        return kept.codePoints().filter(Character::isLetter).count() >= 3 ? kept : null;
    }

    /**
     * Name shown to Vietnamese users: the OpenStreetMap "name:vi" tag when there is one, else the main name
     * when it is written in Latin letters, else the English / international name. Null when the place has
     * only a name in a foreign script (for example a Korean restaurant tagged only in Hangul); no name is
     * ever made up or translated.
     */
    static String displayName(String name, Map<String, Object> raw) {
        String vi = tag(raw, "name:vi");
        if (vi != null && isLatin(vi)) {
            return vi;
        }
        if (name != null && !name.isBlank() && isLatin(name)) {
            return name.trim();
        }
        for (String key : FALLBACK_NAME_TAGS) {
            String v = tag(raw, key);
            if (v != null && isLatin(v)) {
                return v;
            }
        }
        return readableName(name);
    }

    private static String tag(Map<String, Object> raw, String key) {
        Object v = raw == null ? null : raw.get(key);
        return v == null || v.toString().isBlank() ? null : v.toString().trim();
    }

    private static final List<String> OSM_GONE_PREFIXES =
            List.of("disused:", "abandoned:", "was:", "demolished:", "razed:", "removed:", "destroyed:");

    /**
     * OpenStreetMap has no business status. A shop is taken as closed when its raw tags carry a lifecycle
     * prefix (disused:amenity …), opening_hours "closed" / "off", or a closed mark in its name; otherwise
     * OPERATIONAL as before.
     */
    static String osmStatus(String name, Map<String, Object> raw) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("đã đóng cửa") || n.contains("ngừng hoạt động") || n.contains("ngừng kinh doanh")
                || n.contains("(closed)") || n.contains("permanently closed")) {
            return "CLOSED_PERMANENTLY";
        }
        if (raw != null) {
            for (Map.Entry<String, Object> e : raw.entrySet()) {
                String k = e.getKey() == null ? "" : e.getKey().toLowerCase(java.util.Locale.ROOT);
                if (OSM_GONE_PREFIXES.stream().anyMatch(k::startsWith)) {
                    return "CLOSED_PERMANENTLY";
                }
                String v = e.getValue() == null ? "" : e.getValue().toString().trim().toLowerCase(java.util.Locale.ROOT);
                if ((k.equals("opening_hours") && (v.equals("closed") || v.equals("off")))
                        || (k.equals("end_date") && !v.isEmpty())) {
                    return "CLOSED_PERMANENTLY";
                }
            }
        }
        return "OPERATIONAL";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Contact(String phone, String website, String email) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiMedia(String description) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Geometry(String type, Object coordinates) { }
}
