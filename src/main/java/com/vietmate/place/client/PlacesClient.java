package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * Geoapify Geocoding / Places Text Search client (API-02).
 * Finds the best match for a place name in Vietnam and returns its coordinates
 * and status.
 */
@Component
public class PlacesClient {

    static final String SEARCH_URL = "https://api.geoapify.com/v1/geocode/search";
    static final String REVERSE_URL = "https://api.geoapify.com/v1/geocode/reverse";
    static final String PLACES_URL = "https://api.geoapify.com/v2/places";
    // Valid Geoapify v2 Places top-level categories (passing an unknown category causes HTTP 400)
    private static final String NEARBY_POI_CATEGORIES =
            "accommodation,catering,tourism,entertainment,leisure,commercial";
    private static final double MAX_NEARBY_POI_KM = 0.065;      // 65 m radius for POI snap
    private static final double MAX_REVERSE_NAME_KM = 0.038;    // 38 m cap for reverse-geocode building names

    private final RestClient restClient;
    private final MapsProperties properties;
    private TripadvisorTerraClient tripadvisorClient;

    public PlacesClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTripadvisorClient(TripadvisorTerraClient tripadvisorClient) {
        this.tripadvisorClient = tripadvisorClient;
    }

    /**
     * Searches one place via Geoapify Geocoding API (API-02).
     *
     * @param query    place name, e.g. "Hồ Xuân Hương"
     * @param cityHint destination added to the query so that the right city is
     *                 matched, e.g. "Đà Lạt"
     * @return the first match, or empty when nothing is found
     * @throws MapsApiException when the key is missing or Geoapify returns an error
     */
    public Optional<PlaceInfo> searchPlace(String query, String cityHint) {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        String text = cityHint == null || cityHint.isBlank() ? query : query + ", " + cityHint;
        LatLng center = knownDestinationCenter(cityHint);

        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromUriString(SEARCH_URL)
                .queryParam("text", text)
                .queryParam("lang", "vi")
                .queryParam("filter", "countrycode:vn")
                .queryParam("limit", 5)
                .queryParam("format", "json")
                .queryParam("apiKey", properties.apiKey());
        if (center != null) {
            uriBuilder.queryParam("bias", "proximity:" + center.longitude() + "," + center.latitude());
        }
        URI uri = uriBuilder.build().encode().toUri();

        GeocodeResponse response;
        try {
            response = restClient.get().uri(uri)
                    .retrieve()
                    .body(GeocodeResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Places API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.results() == null || response.results().isEmpty()) {
            return Optional.empty();
        }
        // Geoapify always answers something: "Núi Lang Bian, Đà Lạt" came back as the street "Chi Lăng" in the
        // city centre with confidence 0. Only a confident match or one whose name matches the query is used.
        GeocodeResult first = response.results().stream()
                .filter(r -> trustworthy(r, query))
                .findFirst()
                .orElse(null);
        if (first == null) {
            GeocodeResult top = response.results().get(0);
            PlaceInfo unsure = toPlaceInfo(top, query);
            return Optional.of(new PlaceInfo(unsure.placeId(), query, text, null, unsure.businessStatus(), List.of()));
        }
        PlaceInfo info = toPlaceInfo(first, query);
        // Reject coarse administrative centroids (city/county/state/country/postcode) when searching a specific POI,
        // preventing multiple unfound restaurants/sights from collapsing onto the city center (0m) or jumping 80km away.
        if (first.resultType() != null && info.location() != null) {
            String rt = first.resultType().trim().toLowerCase(java.util.Locale.ROOT);
            boolean isCoarseAdmin = rt.equals("city") || rt.equals("county") || rt.equals("state")
                    || rt.equals("country") || rt.equals("postcode");
            boolean queryIsCityItself = cityHint != null && query != null
                    && query.trim().equalsIgnoreCase(cityHint.trim());
            if (isCoarseAdmin && !queryIsCityItself) {
                return Optional.of(new PlaceInfo(info.placeId(), info.name(), text, null, info.businessStatus(), info.openingPeriods()));
            }
        }
        if (center != null && info.location() != null) {
            double dist = center.haversineKm(info.location());
            if (dist > 110.0) {
                // Reject out-of-province POI match (e.g. matched Hanoi/Hoa Binh when destination is Ha Giang)
                // Never invent a location: a null location means "not found on the map" for the caller
                return Optional.of(new PlaceInfo(info.placeId(), info.name(), text, null, info.businessStatus(), info.openingPeriods()));
            }
        }
        return Optional.of(enrichWithTripadvisor(info, query, cityHint));
    }

    private PlaceInfo enrichWithTripadvisor(PlaceInfo base, String query, String cityHint) {
        if (base == null || tripadvisorClient == null || !tripadvisorClient.isEnrichPlacesEnabled()) {
            return base;
        }
        if (base.hasOpeningHours() && base.businessStatus() != null) {
            return base;
        }
        Optional<TripadvisorTerraClient.TerraPlaceDetail> taOpt = tripadvisorClient.lookupBestMatch(query, cityHint);
        if (taOpt.isEmpty()) {
            return base;
        }
        TripadvisorTerraClient.TerraPlaceDetail ta = taOpt.get();
        String mergedStatus = ta.businessStatus() != null ? ta.businessStatus() : base.businessStatus();
        List<OpeningPeriod> mergedPeriods = !base.openingPeriods().isEmpty()
                ? base.openingPeriods()
                : ta.openingPeriods();
        LatLng mergedLoc = base.location() != null ? base.location() : ta.location();
        return new PlaceInfo(base.placeId(), base.name(), base.address(), mergedLoc, mergedStatus, mergedPeriods);
    }

    /**
     * Reverse geocodes a coordinate (lat, lon) to find the genuinely closest POI or street address.
     * Queries Geoapify Places API (/v2/places) within 65m sorted by true Haversine distance first
     * so POIs without street house numbers (e.g. hotels/cafes right under the pin) beat distant
     * house-numbered buildings across the street; falls back to /v1/geocode/reverse otherwise.
     */
    public Optional<PlaceInfo> reverseGeocode(double lat, double lon) {
        if (!properties.configured()) {
            return Optional.empty();
        }
        LatLng clicked = new LatLng(lat, lon);

        // 1. Check actual map POIs within 65m (/v2/places + /v1/geocode/reverse?type=amenity)
        Optional<PlaceInfo> nearestPoi = findNearestPoi(clicked);
        Optional<PlaceInfo> nearestAmenity = findNearestAmenityReverse(clicked);
        if (nearestPoi.isPresent() && nearestAmenity.isPresent()) {
            double dPoi = nearestPoi.get().location() != null ? clicked.haversineKm(nearestPoi.get().location()) : Double.MAX_VALUE;
            double dAm = nearestAmenity.get().location() != null ? clicked.haversineKm(nearestAmenity.get().location()) : Double.MAX_VALUE;
            return dPoi <= dAm ? nearestPoi : nearestAmenity;
        }
        if (nearestPoi.isPresent()) {
            return nearestPoi;
        }
        if (nearestAmenity.isPresent()) {
            return nearestAmenity;
        }

        // 2. Fallback to reverse geocoding (limit=5) for street/building address
        URI uri = UriComponentsBuilder.fromUriString(REVERSE_URL)
                .queryParam("lat", lat)
                .queryParam("lon", lon)
                .queryParam("limit", 5)
                .queryParam("lang", "vi")
                .queryParam("format", "json")
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        GeocodeResponse response;
        try {
            response = restClient.get().uri(uri)
                    .retrieve()
                    .body(GeocodeResponse.class);
        } catch (Exception e) {
            return Optional.empty();
        }
        if (response == null || response.results() == null || response.results().isEmpty()) {
            return Optional.empty();
        }

        // Only accept a named building/POI from reverse-geocode if it is actually within 38m of the click
        GeocodeResult closestNamed = null;
        double closestNamedKm = Double.MAX_VALUE;
        for (GeocodeResult cand : response.results()) {
            if (cand == null || cand.name() == null || cand.name().isBlank()
                    || cand.lat() == null || cand.lon() == null) {
                continue;
            }
            String rt = cand.resultType() == null ? "" : cand.resultType().toLowerCase(java.util.Locale.ROOT);
            if (rt.equals("street") || rt.equals("district") || rt.equals("city")
                    || rt.equals("county") || rt.equals("state") || rt.equals("postcode")) {
                continue;
            }
            double distKm = clicked.haversineKm(new LatLng(cand.lat(), cand.lon()));
            if (distKm <= MAX_REVERSE_NAME_KM && distKm < closestNamedKm) {
                closestNamedKm = distKm;
                closestNamed = cand;
            }
        }
        if (closestNamed != null) {
            return Optional.of(toPlaceInfo(closestNamed, closestNamed.name().trim()));
        }

        // Otherwise return street/area address at the clicked spot instead of a distant building's name
        GeocodeResult top = response.results().get(0);
        String streetLabel = (top.street() != null && !top.street().isBlank())
                ? "Điểm trên " + top.street().trim()
                : ((top.addressLine1() != null && !top.addressLine1().isBlank()
                        && (top.name() == null || !top.addressLine1().equalsIgnoreCase(top.name())))
                        ? top.addressLine1().trim()
                        : "Điểm đã chấm trên bản đồ");
        String formattedAddr = top.addressLine2() != null && !top.addressLine2().isBlank()
                ? (top.street() != null && !top.street().isBlank()
                        ? top.street().trim() + ", " + top.addressLine2().trim()
                        : top.addressLine2().trim())
                : (top.formatted() != null ? top.formatted() : "");
        String id = top.placeId() != null ? top.placeId() : "";
        return Optional.of(new PlaceInfo(id, streetLabel, formattedAddr, clicked, "OPERATIONAL", List.of()));
    }

    private Optional<PlaceInfo> findNearestPoi(LatLng clicked) {
        String circle = String.format(java.util.Locale.US, "circle:%.6f,%.6f,65",
                clicked.longitude(), clicked.latitude());
        String bias = String.format(java.util.Locale.US, "proximity:%.6f,%.6f",
                clicked.longitude(), clicked.latitude());
        URI uri = UriComponentsBuilder.fromUriString(PLACES_URL)
                .queryParam("categories", NEARBY_POI_CATEGORIES)
                .queryParam("filter", circle)
                .queryParam("bias", bias)
                .queryParam("limit", 12)
                .queryParam("lang", "vi")
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        NearbyFeatureCollection fc;
        try {
            fc = restClient.get().uri(uri).retrieve().body(NearbyFeatureCollection.class);
        } catch (Exception e) {
            return Optional.empty();
        }
        if (fc == null || fc.features() == null || fc.features().isEmpty()) {
            return Optional.empty();
        }
        NearbyProps best = null;
        LatLng bestLoc = null;
        double bestKm = Double.MAX_VALUE;
        for (NearbyFeature f : fc.features()) {
            if (f == null || f.properties() == null) {
                continue;
            }
            NearbyProps p = f.properties();
            if (p.name() == null || p.name().isBlank()) {
                continue;
            }
            Double pLat = p.lat();
            Double pLon = p.lon();
            if ((pLat == null || pLon == null) && f.geometry() != null
                    && f.geometry().coordinates() != null && f.geometry().coordinates().size() >= 2) {
                pLon = f.geometry().coordinates().get(0);
                pLat = f.geometry().coordinates().get(1);
            }
            if (pLat == null || pLon == null) {
                continue;
            }
            LatLng loc = new LatLng(pLat, pLon);
            double distKm = clicked.haversineKm(loc);
            if (distKm <= MAX_NEARBY_POI_KM && distKm < bestKm) {
                bestKm = distKm;
                best = p;
                bestLoc = loc;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        String addr = best.formatted() != null && !best.formatted().isBlank()
                ? best.formatted()
                : (best.addressLine2() != null ? best.addressLine2() : "");
        String id = best.placeId() != null ? best.placeId() : best.name().trim();
        return Optional.of(new PlaceInfo(id, best.name().trim(), addr, bestLoc, "OPERATIONAL", List.of()));
    }

    private Optional<PlaceInfo> findNearestAmenityReverse(LatLng clicked) {
        URI uri = UriComponentsBuilder.fromUriString(REVERSE_URL)
                .queryParam("lat", clicked.latitude())
                .queryParam("lon", clicked.longitude())
                .queryParam("type", "amenity")
                .queryParam("limit", 5)
                .queryParam("lang", "vi")
                .queryParam("format", "json")
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        GeocodeResponse response;
        try {
            response = restClient.get().uri(uri).retrieve().body(GeocodeResponse.class);
        } catch (Exception e) {
            return Optional.empty();
        }
        if (response == null || response.results() == null || response.results().isEmpty()) {
            return Optional.empty();
        }
        GeocodeResult best = null;
        double bestKm = Double.MAX_VALUE;
        for (GeocodeResult r : response.results()) {
            if (r == null || r.name() == null || r.name().isBlank() || r.lat() == null || r.lon() == null) {
                continue;
            }
            double d = clicked.haversineKm(new LatLng(r.lat(), r.lon()));
            if (d <= MAX_NEARBY_POI_KM && d < bestKm) {
                bestKm = d;
                best = r;
            }
        }
        return best == null ? Optional.empty() : Optional.of(toPlaceInfo(best, best.name().trim()));
    }

    /**
     * Approximate center coordinates of popular travel destinations and provinces
     * in Vietnam (GBR-01/UC043/UC044).
     */
    public static LatLng knownDestinationCenter(String destination) {
        if (destination == null || destination.isBlank()) {
            return null;
        }
        String norm = destination.trim().toLowerCase(java.util.Locale.ROOT);
        if (norm.contains("nha trang") || norm.contains("khánh hòa") || norm.contains("khanh hoa")) {
            return new LatLng(12.2450, 109.1943);
        }
        if (norm.contains("đà nẵng") || norm.contains("da nang") || norm.contains("hải châu")
                || norm.contains("sơn trà")) {
            return new LatLng(16.0544, 108.2022);
        }
        if (norm.contains("hội an") || norm.contains("hoi an") || norm.contains("quảng nam")
                || norm.contains("quang nam")) {
            return new LatLng(15.8801, 108.3380);
        }
        if (norm.contains("đà lạt") || norm.contains("da lat") || norm.contains("lâm đồng")
                || norm.contains("lam dong")) {
            return new LatLng(11.9404, 108.4583);
        }
        if (norm.contains("huế") || norm.contains("hue") || norm.contains("thừa thiên")
                || norm.contains("thua thien")) {
            return new LatLng(16.4637, 107.5909);
        }
        if (norm.contains("hà nội") || norm.contains("ha noi")) {
            return new LatLng(21.0285, 105.8542);
        }
        if (norm.contains("hồ chí minh") || norm.contains("ho chi minh") || norm.contains("sài gòn")
                || norm.contains("sai gon") || norm.contains("tphcm")) {
            return new LatLng(10.7769, 106.7009);
        }
        if (norm.contains("phú quốc") || norm.contains("phu quoc") || norm.contains("kiên giang")
                || norm.contains("kien giang")) {
            return new LatLng(10.2289, 103.9572);
        }
        if (norm.contains("sa pa") || norm.contains("sapa") || norm.contains("lào cai") || norm.contains("lao cai")) {
            return new LatLng(22.3364, 103.8438);
        }
        if (norm.contains("vũng tàu") || norm.contains("vung tau") || norm.contains("bà rịa")
                || norm.contains("ba ria")) {
            return new LatLng(10.3460, 107.0843);
        }
        if (norm.contains("hạ long") || norm.contains("ha long") || norm.contains("quảng ninh")
                || norm.contains("quang ninh")) {
            return new LatLng(20.9505, 107.0734);
        }
        if (norm.contains("ninh bình") || norm.contains("ninh binh")) {
            return new LatLng(20.2506, 105.9745);
        }
        if (norm.contains("quy nhơn") || norm.contains("quy nhon") || norm.contains("bình định")
                || norm.contains("binh dinh")) {
            return new LatLng(13.7820, 109.2197);
        }
        if (norm.contains("phan thiết") || norm.contains("phan thiet") || norm.contains("mũi né")
                || norm.contains("mui ne") || norm.contains("bình thuận") || norm.contains("binh thuan")) {
            return new LatLng(10.9804, 108.2615);
        }
        if (norm.contains("cần thơ") || norm.contains("can tho")) {
            return new LatLng(10.0452, 105.7469);
        }
        if (norm.contains("buôn ma thuột") || norm.contains("buon ma thuot") || norm.contains("đắk lắk")
                || norm.contains("dak lak")) {
            return new LatLng(12.6667, 108.0383);
        }
        if (norm.contains("phú yên") || norm.contains("phu yen") || norm.contains("tuy hòa")
                || norm.contains("tuy hoa")) {
            return new LatLng(13.0882, 109.3175);
        }
        if (norm.contains("cao bằng") || norm.contains("cao bang")) {
            return new LatLng(22.6666, 106.2575);
        }
        if (norm.contains("hà giang") || norm.contains("ha giang") || norm.contains("đồng văn")
                || norm.contains("dong van") || norm.contains("quản bạ") || norm.contains("mèo vạc")) {
            return new LatLng(22.8233, 104.9839);
        }
        if (norm.contains("tuyên quang") || norm.contains("tuyen quang")) {
            return new LatLng(21.8236, 105.2142);
        }
        if (norm.contains("gia lai") || norm.contains("pleiku")) {
            return new LatLng(13.9833, 108.0000);
        }
        if (norm.contains("mộc châu") || norm.contains("moc chau") || norm.contains("sơn la") || norm.contains("son la")) {
            return new LatLng(20.8444, 104.6397);
        }
        if (norm.contains("điện biên") || norm.contains("dien bien")) {
            return new LatLng(21.3860, 103.0230);
        }
        if (norm.contains("hải phòng") || norm.contains("hai phong") || norm.contains("cát bà") || norm.contains("cat ba")) {
            return new LatLng(20.8449, 106.6881);
        }
        if (norm.contains("quảng bình") || norm.contains("quang binh") || norm.contains("đồng hới")
                || norm.contains("dong hoi") || norm.contains("phong nha")) {
            return new LatLng(17.4704, 106.6022);
        }
        return null;
    }

    /**
     * No made-up coordinates: a place without a real location stays without one, so that
     * the route page and the feasibility check report it (UC043, UC058, MSG72) instead of
     * drawing an invented point. Kept so the callers compile; always returns null.
     */
    public static LatLng fallbackCoordinateInDestination(String destination, String placeName) {
        return null;
    }

    /** Lowest Geoapify confidence accepted when the result name does not match the query. */
    static final double MIN_CONFIDENCE = 0.6;

    /** Words that name a kind of place, not the place itself ("Thác Prenn" → "prenn"). */
    private static final java.util.regex.Pattern GENERIC_WORDS = java.util.regex.Pattern.compile(
            "\\b(khu du lich sinh thai|khu du lich|khu di tich|di tich|thang canh|danh thang|quan the|doi che|doi"
                    + "|nui|thac|ho|chua|den|dinh|nha tho|lang|cho|bao tang|cong vien|vuon quoc gia|vuon|bai bien"
                    + "|bien|bai|hang|dong|deo|canh dong|pho|duong|quan|nha hang|khach san|thon|xa|phuong|tp"
                    + "|thanh pho|tinh|huyen|quan)\\b");

    /** A result is used when Geoapify is confident or its name shares the specific part of the queried name. */
    static boolean trustworthy(GeocodeResult r, String query) {
        if (r == null || r.lat() == null || r.lon() == null) {
            return false;
        }
        double conf = r.rank() == null || r.rank().confidence() == null ? 1.0 : r.rank().confidence();
        if (conf >= MIN_CONFIDENCE) {
            return true;
        }
        return namesMatch(r.name(), query);
    }

    static boolean namesMatch(String resultName, String query) {
        String a = plainName(resultName);
        String q = plainName(query);
        if (a.isEmpty() || q.isEmpty()) {
            return false;
        }
        String coreQ = GENERIC_WORDS.matcher(q).replaceAll(" ").replaceAll("\\s+", " ").trim();
        String coreA = GENERIC_WORDS.matcher(a).replaceAll(" ").replaceAll("\\s+", " ").trim();
        if (coreQ.length() < 3 || coreA.length() < 3) {
            return a.equals(q);
        }
        return coreA.contains(coreQ) || coreQ.contains(coreA);
    }

    private static String plainName(String s) {
        if (s == null) {
            return "";
        }
        String n = java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace('đ', 'd');
        int comma = n.indexOf(',');
        if (comma > 0) {
            n = n.substring(0, comma);   // only the name part of "Thác Prenn, Đà Lạt"
        }
        return n.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    static PlaceInfo toPlaceInfo(GeocodeResult r, String fallbackName) {
        LatLng location = (r.lat() == null || r.lon() == null) ? null : new LatLng(r.lat(), r.lon());
        String name = (r.name() != null && !r.name().isBlank())
                ? r.name()
                : (r.addressLine1() != null && !r.addressLine1().isBlank() ? r.addressLine1() : fallbackName);
        String id = r.placeId() != null ? r.placeId() : name;
        String status = r.businessStatus() != null ? r.businessStatus() : "OPERATIONAL";
        List<OpeningPeriod> periods = r.periods() == null
                ? List.of()
                : r.periods().stream().filter(x -> x.open() != null).map(PlacesClient::toPeriod).toList();
        return new PlaceInfo(id, name, r.formatted(), location, status, periods);
    }

    private static OpeningPeriod toPeriod(Period period) {
        Point open = period.open();
        Point close = period.close();
        return new OpeningPeriod(toDay(open.day()), LocalTime.of(open.hour(), open.minute()),
                close == null ? null : toDay(close.day()),
                close == null ? null : LocalTime.of(close.hour() % 24, close.minute()));
    }

    /** Counts days from 0 = Sunday. */
    static DayOfWeek toDay(int day) {
        return day == 0 ? DayOfWeek.SUNDAY : DayOfWeek.of(day);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeocodeResponse(List<GeocodeResult> results) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GeocodeResult(
            @JsonProperty("place_id") String placeId,
            @JsonProperty("result_type") String resultType,
            String name,
            String street,
            @JsonProperty("address_line1") String addressLine1,
            @JsonProperty("address_line2") String addressLine2,
            String formatted,
            Double lat,
            Double lon,
            String category,
            String businessStatus,
            List<Period> periods,
            Rank rank) {

        GeocodeResult(String placeId, String resultType, String name, String addressLine1, String formatted,
                      Double lat, Double lon, String category, String businessStatus, List<Period> periods) {
            this(placeId, resultType, name, null, addressLine1, null, formatted, lat, lon, category, businessStatus, periods, null);
        }

        GeocodeResult(String placeId, String resultType, String name, String addressLine1, String formatted,
                      Double lat, Double lon, String category, String businessStatus, List<Period> periods, Rank rank) {
            this(placeId, resultType, name, null, addressLine1, null, formatted, lat, lon, category, businessStatus, periods, rank);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NearbyFeatureCollection(List<NearbyFeature> features) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NearbyFeature(NearbyProps properties, NearbyGeometry geometry) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NearbyGeometry(List<Double> coordinates) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NearbyProps(
            @JsonProperty("place_id") String placeId,
            String name,
            @JsonProperty("address_line2") String addressLine2,
            String formatted,
            Double lat,
            Double lon) {
    }

    /** Geoapify rank: confidence 0 – 1 of the match. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Rank(Double confidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Period(Point open, Point close) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Point(int day, int hour, int minute) {
    }
}
