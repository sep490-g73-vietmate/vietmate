package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Routes API computeRoutes with distance and the line to draw (API-03), for the route map (SCR-14, SCR-30).
 * {@link RoutesClient} keeps the minutes-only call used by the feasibility check.
 */
@Component
public class RouteDetailsClient {

    static final String FIELD_MASK = "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline";

    private final RestClient restClient;
    private final MapsProperties properties;

    public RouteDetailsClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * @return empty when Google finds no route for this mode
     * @throws MapsApiException when the key is missing or Google returns an error
     */
    public Optional<RouteInfo> route(LatLng from, LatLng to, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GOOGLE_MAPS_API_KEY is not set");
        }
        Map<String, Object> body = Map.of(
                "origin", waypoint(from),
                "destination", waypoint(to),
                "travelMode", mode.name(),
                "languageCode", "vi");
        RoutesResponse response;
        try {
            response = restClient.post().uri(RoutesClient.ROUTES_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", properties.apiKey())
                    .header("X-Goog-FieldMask", FIELD_MASK)
                    .body(body)
                    .retrieve()
                    .body(RoutesResponse.class);
        } catch (RestClientException e) {
            throw new MapsApiException("Routes API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.routes() == null || response.routes().isEmpty()) {
            return Optional.empty();
        }
        Route r = response.routes().get(0);
        String line = r.polyline() == null ? null : r.polyline().encodedPolyline();
        return Optional.of(new RouteInfo(r.distanceMeters() == null ? 0 : r.distanceMeters(),
                RoutesClient.parseMinutes(r.duration()), line, mode));
    }

    private static Map<String, Object> waypoint(LatLng p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.latitude(), "longitude", p.longitude())));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoutesResponse(List<Route> routes) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Route(String duration, Integer distanceMeters, Polyline polyline) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Polyline(String encodedPolyline) { }
}
