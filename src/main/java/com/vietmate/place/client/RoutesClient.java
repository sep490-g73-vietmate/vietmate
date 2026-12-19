package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Geoapify Routing & Route Matrix client (API-04).
 * Returns travel time between two points in minutes or a distance/duration matrix across stops.
 */
@Component
public class RoutesClient {

    static final String ROUTES_URL = "https://api.geoapify.com/v1/routing";
    static final String MATRIX_URL = "https://api.geoapify.com/v1/routematrix";

    private final RestClient restClient;
    private final MapsProperties properties;

    public RoutesClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Travel time from {@code from} to {@code to}, rounded up to whole minutes via Geoapify Routing API (API-04).
     *
     * @return empty when Geoapify finds no route for this mode
     * @throws MapsApiException when the key is missing or Geoapify returns an error
     */
    public OptionalInt travelMinutes(LatLng from, LatLng to, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        String key = from.latitude() + "," + from.longitude() + "|" + to.latitude() + "," + to.longitude() + "|" + m;
        OptionalInt known = minutesCache.get(key);
        if (known != null) {
            return known;
        }
        OptionalInt minutes = requestMinutes(from, to, m);
        minutesCache.put(key, minutes);
        return minutes;
    }

    /** Travel times already asked for: every manual edit checks the whole trip again with mostly the same legs. */
    private static final int MAX_CACHED_LEGS = 3000;
    private final Map<String, OptionalInt> minutesCache = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, OptionalInt> eldest) {
                    return size() > MAX_CACHED_LEGS;
                }
            });

    private OptionalInt requestMinutes(LatLng from, LatLng to, TravelMode m) {
        String waypoints = from.latitude() + "," + from.longitude() + "|" + to.latitude() + "," + to.longitude();
        URI uri = UriComponentsBuilder.fromUriString(ROUTES_URL)
                .queryParam("waypoints", waypoints)
                .queryParam("mode", m.geoapifyMode())
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        RoutingResponse response;
        try {
            response = restClient.get().uri(uri)
                    .retrieve()
                    .body(RoutingResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Routing API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.features() == null || response.features().isEmpty()) {
            return OptionalInt.empty();
        }
        RouteProperties props = response.features().get(0).properties();
        if (props == null || props.time() == null) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(secondsToMinutes(props.time()));
    }

    /**
     * Computes a distance and travel-time matrix for the given waypoints (API-04 Route Matrix).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> waypoints, TravelMode mode) {
        return computeRouteMatrix(waypoints, waypoints, mode);
    }

    /**
     * Computes a distance and travel-time matrix between origins and destinations via Geoapify Route Matrix API (API-04).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> origins, List<LatLng> destinations, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        if (origins == null || origins.isEmpty() || destinations == null || destinations.isEmpty()) {
            return List.of();
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        Map<String, Object> body = Map.of(
                "mode", m.geoapifyMode(),
                "sources", origins.stream().map(RoutesClient::matrixLocation).toList(),
                "targets", destinations.stream().map(RoutesClient::matrixLocation).toList()
        );
        URI uri = UriComponentsBuilder.fromUriString(MATRIX_URL)
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        MatrixResponse response;
        try {
            response = restClient.post().uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(MatrixResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Route Matrix API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.sourcesToTargets() == null || response.sourcesToTargets().isEmpty()) {
            return List.of();
        }
        List<RouteMatrixElement> result = new ArrayList<>();
        for (int i = 0; i < response.sourcesToTargets().size(); i++) {
            List<MatrixCell> row = response.sourcesToTargets().get(i);
            if (row == null) continue;
            for (int j = 0; j < row.size(); j++) {
                MatrixCell cell = row.get(j);
                if (cell == null) continue;
                int originIdx = cell.sourceIndex() != null ? cell.sourceIndex() : i;
                int destIdx = cell.targetIndex() != null ? cell.targetIndex() : j;
                int meters = cell.distance() == null ? 0 : (int) Math.round(cell.distance());
                int seconds = cell.time() == null ? 0 : (int) Math.round(cell.time());
                if (meters <= 0 && seconds <= 0 && originIdx != destIdx) {
                    continue;
                }
                result.add(RouteMatrixElement.of(originIdx, destIdx, meters, seconds));
            }
        }
        result.sort(Comparator.comparingInt(RouteMatrixElement::originIndex)
                .thenComparingInt(RouteMatrixElement::destinationIndex));
        return result;
    }

    private static Map<String, Object> matrixLocation(LatLng p) {
        return Map.of("location", List.of(p.longitude(), p.latitude()));
    }

    static int secondsToMinutes(double seconds) {
        if (seconds <= 0) {
            return 0;
        }
        return (int) Math.ceil(seconds / 60.0);
    }

    /** Kept for compatibility with duration strings such as "1234s". */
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
    record RoutingResponse(List<RouteFeature> features) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteFeature(RouteProperties properties) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteProperties(Double distance, Double time) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MatrixResponse(@JsonProperty("sources_to_targets") List<List<MatrixCell>> sourcesToTargets) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MatrixCell(
            Double distance,
            Double time,
            @JsonProperty("source_index") Integer sourceIndex,
            @JsonProperty("target_index") Integer targetIndex
    ) { }
}
