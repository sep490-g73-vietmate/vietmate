package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Places API (New) – Text Search (API-02). Finds the best match for a place name and returns
 * its location, business status and regular opening hours.
 */
@Component
public class PlacesClient {

    static final String SEARCH_URL = "https://places.googleapis.com/v1/places:searchText";
    static final String FIELD_MASK = "places.id,places.displayName,places.formattedAddress,places.location,"
            + "places.businessStatus,places.regularOpeningHours";

    private final RestClient restClient;
    private final MapsProperties properties;

    public PlacesClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Searches one place.
     *
     * @param query    place name, e.g. "Hồ Xuân Hương"
     * @param cityHint destination added to the query so that the right city is matched, e.g. "Đà Lạt"
     * @return the first match, or empty when nothing is found
     * @throws MapsApiException when the key is missing or Google returns an error
     */
    public Optional<PlaceInfo> searchPlace(String query, String cityHint) {
        if (!properties.configured()) {
            throw new MapsApiException("GOOGLE_MAPS_API_KEY is not set");
        }
        String text = cityHint == null || cityHint.isBlank() ? query : query + ", " + cityHint;
        SearchResponse response;
        try {
            response = restClient.post().uri(SEARCH_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", FIELD_MASK)
                    .body(Map.of("textQuery", text, "languageCode", "vi", "regionCode", "VN", "pageSize", 1))
                    .retrieve()
                    .body(SearchResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Places API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.places() == null || response.places().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(toPlaceInfo(response.places().get(0)));
    }

    static PlaceInfo toPlaceInfo(Place p) {
        LatLng location = p.location() == null ? null : new LatLng(p.location().latitude(), p.location().longitude());
        String name = p.displayName() == null ? null : p.displayName().text();
        List<OpeningPeriod> periods = p.regularOpeningHours() == null || p.regularOpeningHours().periods() == null
                ? List.of()
                : p.regularOpeningHours().periods().stream().filter(x -> x.open() != null).map(PlacesClient::toPeriod).toList();
        return new PlaceInfo(p.id(), name, p.formattedAddress(), location, p.businessStatus(), periods);
    }

    private static OpeningPeriod toPeriod(Period period) {
        Point open = period.open();
        Point close = period.close();
        return new OpeningPeriod(toDay(open.day()), LocalTime.of(open.hour(), open.minute()),
                close == null ? null : toDay(close.day()),
                close == null ? null : LocalTime.of(close.hour() % 24, close.minute()));
    }

    /** Places API counts days from 0 = Sunday. */
    static DayOfWeek toDay(int placesDay) {
        return placesDay == 0 ? DayOfWeek.SUNDAY : DayOfWeek.of(placesDay);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(List<Place> places) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Place(String id, DisplayName displayName, String formattedAddress, Location location,
                 String businessStatus, OpeningHours regularOpeningHours) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DisplayName(String text) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Location(double latitude, double longitude) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OpeningHours(List<Period> periods) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Period(Point open, Point close) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Point(int day, int hour, int minute) { }
}
