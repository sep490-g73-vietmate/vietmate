package com.vietmate.place.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Geoapify Routing & Route Matrix client with distance, duration and encoded polyline (API-04),
 * for the route map and trip route pages (SCR-14, SCR-16, SCR-30, UC058).
 */
@Component
public class RouteDetailsClient {

    private final RestClient restClient;
    private final MapsProperties properties;
    private final RoutesClient routesClient;

    public RouteDetailsClient(@Qualifier("mapsRestClient") RestClient restClient, MapsProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
        this.routesClient = new RoutesClient(restClient, properties);
    }

    /**
     * Computes route distance, travel time and road polyline via Geoapify Routing API (API-04).
     *
     * @return empty when Geoapify finds no route for this mode
     * @throws MapsApiException when the key is missing or Geoapify returns an error
     */
    public Optional<RouteInfo> route(LatLng from, LatLng to, TravelMode mode) {
        if (!properties.configured()) {
            throw new MapsApiException("GEOAPIFY_API_KEY is not set");
        }
        TravelMode m = mode == null ? TravelMode.DRIVE : mode;
        String waypoints = from.latitude() + "," + from.longitude() + "|" + to.latitude() + "," + to.longitude();
        URI uri = UriComponentsBuilder.fromUriString(RoutesClient.ROUTES_URL)
                .queryParam("waypoints", waypoints)
                .queryParam("mode", m.geoapifyMode())
                .queryParam("lang", "vi")
                .queryParam("apiKey", properties.apiKey())
                .build()
                .encode()
                .toUri();
        RoutingFeatureCollection response;
        try {
            response = restClient.get().uri(uri)
                    .retrieve()
                    .body(RoutingFeatureCollection.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST || e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new MapsApiException("Geoapify Routing API call failed: " + e.getMessage(), e);
        } catch (RestClientException e) {
            throw new MapsApiException("Geoapify Routing API call failed: " + e.getMessage(), e);
        }
        if (response == null || response.features() == null || response.features().isEmpty()) {
            return Optional.empty();
        }
        RouteFeature f = response.features().get(0);
        if (f.properties() == null) {
            return Optional.empty();
        }
        int distanceMeters = f.properties().distance() == null ? 0 : (int) Math.round(f.properties().distance());
        int durationMinutes = f.properties().time() == null ? 0 : RoutesClient.secondsToMinutes(f.properties().time());
        if (distanceMeters <= 0 && durationMinutes <= 0) {
            return Optional.empty();
        }
        String encodedPolyline = f.properties().encodedPolyline() != null
                ? f.properties().encodedPolyline()
                : encodeGeometry(f.geometry());
        return Optional.of(new RouteInfo(distanceMeters, Math.max(1, durationMinutes), encodedPolyline, m));
    }

    /**
     * Computes a distance and travel-time matrix for a list of waypoints (API-04 Route Matrix).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> waypoints, TravelMode mode) {
        return routesClient.computeRouteMatrix(waypoints, mode);
    }

    /**
     * Computes a distance and travel-time matrix between origins and destinations (API-04 Route Matrix).
     */
    public List<RouteMatrixElement> computeRouteMatrix(List<LatLng> origins, List<LatLng> destinations, TravelMode mode) {
        return routesClient.computeRouteMatrix(origins, destinations, mode);
    }

    /**
     * Encodes a GeoJSON LineString or MultiLineString (`[lon, lat]` coordinates) into a compact
     * Google-compatible encoded polyline string so the frontend map can decode and draw the road path.
     */
    static String encodeGeometry(RouteGeometry geometry) {
        if (geometry == null || geometry.coordinates() == null) {
            return null;
        }
        List<LatLng> points = new ArrayList<>();
        flattenCoordinates(geometry.coordinates(), points);
        if (points.isEmpty()) {
            return null;
        }
        return encodePolyline(points);
    }

    @SuppressWarnings("unchecked")
    private static void flattenCoordinates(Object node, List<LatLng> out) {
        if (!(node instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        Object first = list.get(0);
        if (first instanceof Number && list.size() >= 2 && list.get(1) instanceof Number) {
            double lon = ((Number) first).doubleValue();
            double lat = ((Number) list.get(1)).doubleValue();
            out.add(new LatLng(lat, lon));
        } else {
            for (Object child : list) {
                flattenCoordinates(child, out);
            }
        }
    }

    static String encodePolyline(List<LatLng> points) {
        StringBuilder result = new StringBuilder();
        long prevLat = 0;
        long prevLng = 0;
        for (LatLng pt : points) {
            long lat = Math.round(pt.latitude() * 1e5);
            long lng = Math.round(pt.longitude() * 1e5);
            encodeValue(lat - prevLat, result);
            encodeValue(lng - prevLng, result);
            prevLat = lat;
            prevLng = lng;
        }
        return result.toString();
    }

    private static void encodeValue(long v, StringBuilder result) {
        v = v < 0 ? ~(v << 1) : (v << 1);
        while (v >= 0x20) {
            result.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        result.append((char) (v + 63));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RoutingFeatureCollection(List<RouteFeature> features) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteFeature(RouteProperties properties, RouteGeometry geometry) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteProperties(Double distance, Double time, String encodedPolyline) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RouteGeometry(String type, Object coordinates) { }
}
