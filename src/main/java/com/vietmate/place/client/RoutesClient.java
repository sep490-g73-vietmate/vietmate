package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.TravelMode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/** Routes API – computeRoutes (API-03). Returns the travel time between two points in minutes. */
@Component
public class RoutesClient {

    static final String ROUTES_URL = "https://routes.googleapis.com/directions/v2:computeRoutes";

    private final RestClient restClient;
    private final MapsProperties properties;

    public RoutesClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Travel time from {@code from} to {@code to}, rounded up to whole minutes.
     *
     * @return empty when Google finds no route for this mode
     * @throws MapsApiException when the key is missing or Google returns an error
     */
    public OptionalInt travelMinutes(LatLng from, LatLng to, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GOOGLE_MAPS_API_KEY is not set");
        }
        Map<String, Object> body = Map.of(
                "origin", waypoint(from),
                "destination", waypoint(to),
                "travelMode", mode.name());
        RoutesResponse response;
        try {
            response = restClient.post().uri(ROUTES_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", "routes.duration")
                    .body(body)
                    .retrieve()
                    .body(RoutesResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Routes API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.routes() == null || response.routes().isEmpty()) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(parseMinutes(response.routes().get(0).duration()));
    }

    private static Map<String, Object> waypoint(LatLng p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.latitude(), "longitude", p.longitude())));
    }

    /** Routes API writes durations as seconds with an "s" suffix, e.g. "1234s". */
    static int parseMinutes(String duration) {
        if (duration == null || duration.isBlank()) {
            return 0;
        }
        double seconds = Double.parseDouble(duration.trim().replace("s", ""));
        return (int) Math.ceil(seconds / 60.0);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoutesResponse(List<Route> routes) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Route(String duration) { }
}
