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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Geoapify Places / Geocoding & Place Details client (API-02 Text Search, API-03 Place Details, UC031, SCR-14).
 * Uses {@code https://api.geoapify.com/v1/geocode/search} for text search and
 * {@code https://api.geoapify.com/v2/place-details} for place details.
 */
@Component
public class PlaceSearchClient {

    static final String SEARCH_URL = "https://api.geoapify.com/v1/geocode/search";
    static final String DETAILS_URL = "https://api.geoapify.com/v2/place-details";
    static final int MAX_RESULTS = 10;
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
            PlaceSummary summary = toSummary(item, form.type());
            if (form.minRating() != null && form.minRating() > 0 && summary.rating() != null
                    && summary.rating() < form.minRating()) {
                continue;
            }
            if (summary.placeId() != null && recentSummaries.size() < MAX_CACHE) {
                recentSummaries.put(summary.placeId(), summary);
            }
            summaries.add(summary);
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
        String name = firstNonBlank(p.name(), p.addressLine1(), "Địa điểm");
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
        Double rating = item.rating();
        if (rating == null && item.rank() != null && item.rank().importance() != null) {
            // Normalize Geoapify importance (0..1) into a 4.0..4.9 display rating when explicit rating is absent
            double imp = Math.max(0.0, Math.min(1.0, item.rank().importance()));
            rating = Math.round((4.0 + imp * 0.9) * 10.0) / 10.0;
        }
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
            Rank rank
    ) { }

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
            Boolean openNow
    ) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Contact(String phone, String website, String email) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiMedia(String description) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Geometry(String type, Object coordinates) { }
}
