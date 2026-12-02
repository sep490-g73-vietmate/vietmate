package com.vietmate.place.controller;

import com.vietmate.place.client.TripadvisorTerraClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JSON used by the map pages to draw a route between two points (FE-03, API-03). Owner: Tỉnh.
 * Errors come back as {"ok": false, "message": "..."} so that the page can show them next to the map.
 */
@RestController
public class PlaceApiController {

    private final PlaceService placeService;
    private TripadvisorTerraClient tripadvisorClient;

    public PlaceApiController(PlaceService placeService) {
        this.placeService = placeService;
    }

    @Autowired(required = false)
    public void setTripadvisorClient(TripadvisorTerraClient tripadvisorClient) {
        this.tripadvisorClient = tripadvisorClient;
    }

    @GetMapping("/api/places/tripadvisor/search")
    public ResponseEntity<Map<String, Object>> searchTripadvisor(
            @RequestParam String query,
            @RequestParam(required = false) String city) {
        if (tripadvisorClient == null || !tripadvisorClient.isConfigured()) {
            return ResponseEntity.ok(Map.of("ok", false, "message", "TRIPADVISOR_API_KEY chưa được cấu hình."));
        }
        List<TripadvisorTerraClient.TerraPlaceDetail> items = tripadvisorClient.searchLocations(query, city);
        return ResponseEntity.ok(Map.of("ok", true, "count", items.size(), "data", items));
    }

    @GetMapping("/api/places/tripadvisor/{locationId}")
    public ResponseEntity<Map<String, Object>> tripadvisorDetail(@PathVariable long locationId) {
        if (tripadvisorClient == null || !tripadvisorClient.isConfigured()) {
            return ResponseEntity.ok(Map.of("ok", false, "message", "TRIPADVISOR_API_KEY chưa được cấu hình."));
        }
        Optional<TripadvisorTerraClient.TerraPlaceDetail> detail = tripadvisorClient.getLocationDetail(locationId);
        if (detail.isEmpty()) {
            return ResponseEntity.ok(Map.of("ok", false, "message", "Không tìm thấy địa điểm trên Tripadvisor."));
        }
        return ResponseEntity.ok(Map.of("ok", true, "data", detail.get()));
    }

    @GetMapping("/places/route")
    public ResponseEntity<Map<String, Object>> route(@RequestParam double fromLat, @RequestParam double fromLng,
                                                     @RequestParam double toLat, @RequestParam double toLng,
                                                     @RequestParam(defaultValue = "DRIVE") TravelMode mode) {
        Map<String, Object> body = new LinkedHashMap<>();
        LatLng from = new LatLng(fromLat, fromLng);
        LatLng to = new LatLng(toLat, toLng);
        if (from.equals(to) || from.haversineKm(to) < 0.05) {
            body.put("ok", true);
            body.put("distanceMeters", 0);
            body.put("durationMinutes", 5);
            body.put("distanceText", "Cùng khu vực");
            body.put("durationText", "~5 phút đi bộ");
            body.put("referenceOnly", true);
            body.put("mode", mode.name());
            return ResponseEntity.ok(body);
        }
        try {
            Optional<RouteInfo> route = placeService.route(from, to, mode);
            if (route.isEmpty()) {
                body.put("ok", false);
                body.put("message", "Không tìm thấy đường đi phù hợp với phương tiện này.");
                return ResponseEntity.ok(body);
            }
            RouteInfo r = route.get();
            body.put("ok", true);
            body.put("distanceMeters", r.distanceMeters());
            body.put("durationMinutes", r.durationMinutes());
            body.put("distanceText", "~" + r.distanceText());
            body.put("durationText", "~" + r.durationText());
            body.put("referenceOnly", true);
            body.put("polyline", r.encodedPolyline());
            body.put("mode", r.mode().name());
            return ResponseEntity.ok(body);
        } catch (PlaceRuleException e) {
            body.put("ok", false);
            body.put("message", e.getMessage());
            return ResponseEntity.ok(body);
        }
    }
}
