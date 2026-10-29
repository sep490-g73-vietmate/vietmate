package com.vietmate.place.service.impl;

import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.client.RoutesClient;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceLookupService;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wraps the Places and Routes clients with a small in-memory cache, so the same place or leg
 * is not paid for twice while one itinerary (or one evaluation run) is checked.
 */
@Service
public class PlaceLookupServiceImpl implements PlaceLookupService {

    private static final int MAX_CACHE = 2_000;

    private final PlacesClient placesClient;
    private final RoutesClient routesClient;
    private final MapsProperties properties;
    private final Map<String, Optional<PlaceInfo>> placeCache = new ConcurrentHashMap<>();
    private final Map<String, OptionalInt> routeCache = new ConcurrentHashMap<>();

    public PlaceLookupServiceImpl(PlacesClient placesClient, RoutesClient routesClient, MapsProperties properties) {
        this.placesClient = placesClient;
        this.routesClient = routesClient;
        this.properties = properties;
    }

    @Override
    public boolean available() {
        return properties.configured();
    }

    @Override
    public Optional<PlaceInfo> findPlace(String name, String destination) {
        String key = (name + "|" + destination).toLowerCase(Locale.ROOT).trim();
        Optional<PlaceInfo> cached = placeCache.get(key);
        if (cached != null) {
            return cached;
        }
        Optional<PlaceInfo> result = placesClient.searchPlace(name, destination);
        if (placeCache.size() < MAX_CACHE) {
            placeCache.put(key, result);
        }
        return result;
    }

    @Override
    public OptionalInt travelMinutes(LatLng from, LatLng to, TravelMode mode) {
        String key = from.latitude() + "," + from.longitude() + ">" + to.latitude() + "," + to.longitude() + ":" + mode;
        OptionalInt cached = routeCache.get(key);
        if (cached != null) {
            return cached;
        }
        OptionalInt result = routesClient.travelMinutes(from, to, mode);
        if (result.isEmpty() && mode != TravelMode.DRIVE) {
            // Two-wheeler and transit routes are not available everywhere; fall back to driving.
            result = routesClient.travelMinutes(from, to, TravelMode.DRIVE);
        }
        if (routeCache.size() < MAX_CACHE) {
            routeCache.put(key, result);
        }
        return result;
    }
}
