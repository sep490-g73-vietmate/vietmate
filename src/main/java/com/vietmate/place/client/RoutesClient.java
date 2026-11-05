package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Routes API – computeRoutes & computeRouteMatrix (API-04).
 * Returns travel time between two points in minutes or a distance/duration matrix across stops.
 */
@Component
public class RoutesClient {

    static final String ROUTES_URL = "https://routes.googleapis.com/directions/v2:computeRoutes";
    static final String MATRIX_URL = "https://routes.googleapis.com/distanceMatrix/v2:computeRouteMatrix";
    static final String MATRIX_FIELD_MASK = "originIndex,destinationIndex,duration,distanceMeters,status";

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

    /**
     * Computes a distance and travel-time matrix for the given waypoints (API-04 computeRouteMatrix).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> waypoints, TravelMode mode) {
        return computeRouteMatrix(waypoints, waypoints, mode);
    }

    /**
     * Computes a distance and travel-time matrix between origins and destinations (API-04 computeRouteMatrix).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> origins, List<LatLng> destinations, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GOOGLE_MAPS_API_KEY is not set");
        }
        if (origins == null || origins.isEmpty() || destinations == null || destinations.isEmpty()) {
            return List.of();
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        Map<String, Object> body = Map.of(
                "origins", origins.stream().map(RoutesClient::matrixWaypoint).toList(),
                "destinations", destinations.stream().map(RoutesClient::matrixWaypoint).toList(),
                "travelMode", m.name()
        );
        MatrixElement[] response;
        try {
            response = restClient.post().uri(MATRIX_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", MATRIX_FIELD_MASK)
                    .body(body)
                    .retrieve()
                    .body(MatrixElement[].class);
        } catch (RestClientException e) {
            throw new MapsApiException("Route Matrix API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.length == 0) {
            return List.of();
        }
        List<RouteMatrixElement> result = new ArrayList<>();
        for (MatrixElement el : response) {
            if (el == null || el.originIndex() == null || el.destinationIndex() == null) {
                continue;
            }
            if (el.status() != null && el.status().code() != null && el.status().code() != 0) {
                continue;
            }
            int meters = el.distanceMeters() == null ? 0 : el.distanceMeters();
            int seconds = parseSeconds(el.duration());
            if (meters <= 0 && seconds <= 0 && !el.originIndex().equals(el.destinationIndex())) {
                continue;
            }
            result.add(RouteMatrixElement.of(el.originIndex(), el.destinationIndex(), meters, seconds));
        }
        result.sort(Comparator.comparingInt(RouteMatrixElement::originIndex)
                .thenComparingInt(RouteMatrixElement::destinationIndex));
        return result;
    }

    private static Map<String, Object> waypoint(LatLng p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.latitude(), "longitude", p.longitude())));
    }

    private static Map<String, Object> matrixWaypoint(LatLng p) {
        return Map.of("waypoint", waypoint(p));
    }

    /** Routes API writes durations as seconds with an "s" suffix, e.g. "1234s". */
    static int parseMinutes(String duration) {
        int seconds = parseSeconds(duration);
        return seconds <= 0 ? 0 : (int) Math.ceil(seconds / 60.0);
    }

    static int parseSeconds(String duration) {
        if (duration == null || duration.isBlank()) {
            return 0;
        }
        double seconds = Double.parseDouble(duration.trim().replace("s", ""));
        return (int) Math.ceil(seconds);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoutesResponse(List<Route> routes) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Route(String duration) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MatrixElement(Integer originIndex, Integer destinationIndex, Integer distanceMeters, String duration, RpcStatus status) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RpcStatus(Integer code, String message) { }
}
