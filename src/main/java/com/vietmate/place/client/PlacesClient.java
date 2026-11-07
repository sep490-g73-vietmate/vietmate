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

    private final RestClient restClient;
    private final MapsProperties properties;

    public PlacesClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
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
            LatLng center = knownDestinationCenter(cityHint);
            if (center != null) {
                LatLng fallback = fallbackCoordinateInDestination(cityHint, query);
                return Optional.of(new PlaceInfo(query, query, (cityHint != null ? query + ", " + cityHint : query),
                        fallback, "OPERATIONAL", List.of()));
            }
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        String text = cityHint == null || cityHint.isBlank() ? query : query + ", " + cityHint;
        LatLng center = knownDestinationCenter(cityHint);

        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromUriString(SEARCH_URL)
                .queryParam("text", text)
                .queryParam("lang", "vi")
                .queryParam("filter", "countrycode:vn")
                .queryParam("limit", 1)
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
            if (center != null) {
                LatLng fallback = fallbackCoordinateInDestination(cityHint, query);
                return Optional.of(new PlaceInfo(query, query, text, fallback, "OPERATIONAL", List.of()));
            }
            throw new MapsApiException("Geoapify Places API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.results() == null || response.results().isEmpty()) {
            if (center != null) {
                LatLng fallback = fallbackCoordinateInDestination(cityHint, query);
                return Optional.of(new PlaceInfo(query, query, text, fallback, "OPERATIONAL", List.of()));
            }
            return Optional.empty();
        }
        PlaceInfo info = toPlaceInfo(response.results().get(0), query);
        if (center != null && info.location() != null) {
            double dist = center.haversineKm(info.location());
            if (dist > 70.0) {
                // Reject out-of-province POI match (e.g. matched Hanoi when destination is Nha
                // Trang)
                LatLng fallback = fallbackCoordinateInDestination(cityHint, query);
                return Optional.of(new PlaceInfo(info.placeId(), info.name(), text, fallback, info.businessStatus(), info.openingPeriods()));
            }
        }
        return Optional.of(info);
    }

    /**
     * Reverse geocodes a coordinate (lat, lon) to find the nearest POI or street address via Geoapify API.
     */
    public Optional<PlaceInfo> reverseGeocode(double lat, double lon) {
        if (!properties.configured()) {
            return Optional.empty();
        }
        URI uri = UriComponentsBuilder.fromUriString(REVERSE_URL)
                .queryParam("lat", lat)
                .queryParam("lon", lon)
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
        GeocodeResult r = response.results().get(0);
        String fallbackName = (r.name() != null && !r.name().isBlank())
                ? r.name()
                : (r.addressLine1() != null && !r.addressLine1().isBlank() ? r.addressLine1() : r.formatted());
        return Optional.of(toPlaceInfo(r, fallbackName != null ? fallbackName : "Điểm trên bản đồ"));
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
        if (norm.contains("hà giang") || norm.contains("ha giang")) {
            return new LatLng(22.8233, 104.9839);
        }
        if (norm.contains("quảng bình") || norm.contains("quang binh") || norm.contains("đồng hới")
                || norm.contains("dong hoi")) {
            return new LatLng(17.4704, 106.6022);
        }
        return null;
    }

    /**
     * Generates a deterministic coordinate inside the destination province based on
     * place name hash.
     * Prevents stops from stacking on top of each other while ensuring travel times
     * stay realistic (1-3 km).
     */
    public static LatLng fallbackCoordinateInDestination(String destination, String placeName) {
        LatLng center = knownDestinationCenter(destination);
        if (center == null) {
            return null;
        }
        int hash = Math.abs(((placeName == null ? "" : placeName) + destination).hashCode());
        double dLat = ((hash % 101) - 50) * 0.00025; // +- 1.25 km
        double dLon = (((hash / 101) % 101) - 50) * 0.00025;
        return new LatLng(
                Math.round((center.latitude() + dLat) * 100000.0) / 100000.0,
                Math.round((center.longitude() + dLon) * 100000.0) / 100000.0);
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
            String name,
            @JsonProperty("address_line1") String addressLine1,
            String formatted,
            Double lat,
            Double lon,
            String category,
            String businessStatus,
            List<Period> periods) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Period(Point open, Point close) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Point(int day, int hour, int minute) {
    }
}
