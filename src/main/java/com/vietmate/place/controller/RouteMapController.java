package com.vietmate.place.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.place.dto.MemberLocation;
import com.vietmate.place.service.LiveLocationService;
import com.vietmate.place.service.PlaceRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * SCR-30 Route Map & Live Location (FE-06, GBR-12). Owner: Tỉnh.
 * The page polls the positions every few seconds; only ACTIVE members of the trip get any data.
 */
@Controller
@RequestMapping("/trips/{tripId}/group/map")
public class RouteMapController {

    private final LiveLocationService liveLocationService;
    private final CurrentUserService currentUserService;
    private final String browserKey;

    public RouteMapController(LiveLocationService liveLocationService, CurrentUserService currentUserService,
                              @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this.liveLocationService = liveLocationService;
        this.currentUserService = currentUserService;
        this.browserKey = browserKey;
    }

    @GetMapping
    public String routeMap(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("map", liveLocationService.map(tripId, userId));
        model.addAttribute("browserKey", browserKey);
        model.addAttribute("staleMinutes", LiveLocationService.STALE_AFTER.toMinutes());
        return "place/trip-map";
    }

    /** Body: {"latitude": 11.94, "longitude": 108.44} from the browser's geolocation. */
    @PostMapping("/location")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> share(@PathVariable Long tripId, @RequestBody Position position,
                                                     Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (position == null || position.latitude() == null || position.longitude() == null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", "Thiếu tọa độ."));
        }
        try {
            liveLocationService.share(tripId, userId, position.latitude(), position.longitude());
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (PlaceRuleException e) {
            return ResponseEntity.ok(Map.of("ok", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/location/stop")
    @ResponseBody
    public Map<String, Object> stop(@PathVariable Long tripId, Authentication auth) {
        liveLocationService.stop(tripId, currentUserService.requireUserId(auth.getName()));
        return Map.of("ok", true);
    }

    @GetMapping("/locations")
    @ResponseBody
    public List<MemberLocation> locations(@PathVariable Long tripId, Authentication auth) {
        return liveLocationService.locations(tripId, currentUserService.requireUserId(auth.getName()));
    }

    public record Position(Double latitude, Double longitude) {
    }
}
