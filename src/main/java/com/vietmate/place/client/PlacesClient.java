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
 * Finds the best match for a place name in Vietnam and returns its coordinates and status.
 */
@Component
public class PlacesClient {

    static final String SEARCH_URL = "https://api.geoapify.com/v1/geocode/search";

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
     * @param cityHint destination added to the query so that the right city is matched, e.g. "Đà Lạt"
     * @return the first match, or empty when nothing is found
     * @throws MapsApiException when the key is missing or Geoapify returns an error
     */
    public Optional<PlaceInfo> searchPlace(String query, String cityHint) {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        String text = cityHint == null || cityHint.isBlank() ? query : query + ", " + cityHint;
        URI uri = UriComponentsBuilder.fromUriString(SEARCH_URL)
                .queryParam("text", text)
                .queryParam("lang", "vi")
                .queryParam("filter", "countrycode:vn")
                .queryParam("limit", 1)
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
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Places API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.results() == null || response.results().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(toPlaceInfo(response.results().get(0), query));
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
    record GeocodeResponse(List<GeocodeResult> results) { }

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
            List<Period> periods
    ) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Period(Point open, Point close) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Point(int day, int hour, int minute) { }
}
