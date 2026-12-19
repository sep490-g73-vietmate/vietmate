package com.vietmate.place.controller;

import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * JSON used by the map pages to draw a route between two points (FE-03, API-03). Owner: Tỉnh.
 * Errors come back as {"ok": false, "message": "..."} so that the page can show them next to the map.
 */
@RestController
public class PlaceApiController {

    private final PlaceService placeService;

    public PlaceApiController(PlaceService placeService) {
        this.placeService = placeService;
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
