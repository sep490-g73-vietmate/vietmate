package com.vietmate.place.controller;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.entity.Place;
import com.vietmate.place.entity.PlaceSource;
import com.vietmate.place.repository.PlaceRepository;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * SCR-14 Search & Place Details + Add Place to Itinerary (FE-03, UC031, UC032). Owner: Tỉnh.
 * Results and details come from Google Places; when Google fails the page shows a message instead of data.
 */
@Controller
public class PlaceController {

    private final PlaceService placeService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;
    private final PlaceRepository placeRepository;
    private final String browserKey;
    private PlacesClient placesClient;

    public PlaceController(PlaceService placeService, @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this(placeService, null, null, null, browserKey);
    }

    @Autowired
    public PlaceController(PlaceService placeService,
                           ItineraryService itineraryService,
                           CurrentUserService currentUserService,
                           PlaceRepository placeRepository,
                           @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this.placeService = placeService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
        this.placeRepository = placeRepository;
        this.browserKey = browserKey;
    }

    @Autowired(required = false)
    public void setPlacesClient(PlacesClient placesClient) {
        this.placesClient = placesClient;
    }

    /**
     * Resolves the nearest place name and address when the user clicks a point on the map.
     */
    @GetMapping("/places/nearest")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getNearestPlace(
            @RequestParam double lat,
            @RequestParam double lon) {
        if (placesClient != null) {
            try {
                Optional<PlaceInfo> rev = placesClient.reverseGeocode(lat, lon);
                if (rev.isPresent()) {
                    PlaceInfo info = rev.get();
                    return ResponseEntity.ok(Map.of(
                            "name", info.name() != null ? info.name() : "Điểm trên bản đồ",
                            "address", info.address() != null ? info.address() : "",
                            "placeId", info.placeId() != null ? info.placeId() : "",
                            "latitude", lat,
                            "longitude", lon
                    ));
                }
            } catch (Exception ignored) {}
        }
        if (placeRepository != null) {
            try {
                LatLng target = new LatLng(lat, lon);
                Place nearest = null;
                double minDist = Double.MAX_VALUE;
                for (Place p : placeRepository.findAll()) {
                    if (p.getLatitude() != null && p.getLongitude() != null) {
                        double d = target.haversineKm(new LatLng(p.getLatitude().doubleValue(), p.getLongitude().doubleValue()));
                        if (d < minDist && d < 1.5) {
                            minDist = d;
                            nearest = p;
                        }
                    }
                }
                if (nearest != null) {
                    return ResponseEntity.ok(Map.of(
                            "name", nearest.getName(),
                            "address", nearest.getAddress() != null ? nearest.getAddress() : "",
                            "placeId", nearest.getGooglePlaceId() != null ? nearest.getGooglePlaceId() : "",
                            "latitude", lat,
                            "longitude", lon
                    ));
                }
            } catch (Exception ignored) {}
        }
        return ResponseEntity.ok(Map.of(
                "name", "Điểm đã chọn (" + String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon) + ")",
                "address", "",
                "placeId", "",
                "latitude", lat,
                "longitude", lon
        ));
    }

    @GetMapping("/places")
    public String search(@RequestParam(required = false) String q,
                         @RequestParam(required = false) String type,
                         @RequestParam(required = false) Double minRating,
                         @RequestParam(required = false) Boolean openNow,
                         @RequestParam(required = false) Double lat,
                         @RequestParam(required = false) Double lng,
                         @RequestParam(required = false) Long tripId,
                         @RequestParam(required = false) Long dayId,
                         Authentication auth,
                         Model model) {
        PlaceSearchForm form = new PlaceSearchForm(q, type, minRating, openNow, lat, lng);
        model.addAttribute("form", form);
        model.addAttribute("types", PlaceSearchForm.TYPES);
        model.addAttribute("available", placeService.available());
        model.addAttribute("browserKey", browserKey);
        populateEditableItineraries(model, auth, tripId, dayId);
        if (form.hasQuery()) {
            try {
                List<PlaceSummary> results = placeService.search(form);
                model.addAttribute("results", results);
            } catch (PlaceRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return "place/search";
    }

    @GetMapping("/places/{placeId}")
    public String details(@PathVariable String placeId,
                          @RequestParam(required = false) Long tripId,
                          @RequestParam(required = false) Long dayId,
                          Authentication auth,
                          Model model) {
        model.addAttribute("browserKey", browserKey);
        populateEditableItineraries(model, auth, tripId, dayId);
        try {
            PlaceDetail place = placeService.details(placeId)
                    .orElseThrow(() -> new NotFoundException("Place " + placeId));
            model.addAttribute("place", place);
        } catch (PlaceRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
        }
        return "place/detail";
    }

    public String addToItinerary(Long tripId,
                                 Long dayId,
                                 String placeId,
                                 String placeName,
                                 String address,
                                 BigDecimal latitude,
                                 BigDecimal longitude,
                                 LocalTime startTime,
                                 LocalTime endTime,
                                 BigDecimal estimatedCost,
                                 String details,
                                 Authentication auth,
                                 RedirectAttributes flash) {
        return addToItinerary(tripId, dayId, placeId, placeName, address, latitude, longitude,
                startTime, endTime, estimatedCost, details, null, null, auth, flash);
    }

    /**
     * Adds a searched/viewed place (or custom place from the map) into a chosen itinerary day (UC031, UC032).
     */
    @PostMapping("/places/add-to-itinerary")
    public String addToItinerary(@RequestParam Long tripId,
                                 @RequestParam Long dayId,
                                 @RequestParam(required = false) String placeId,
                                 @RequestParam String placeName,
                                 @RequestParam(required = false) String address,
                                 @RequestParam(required = false) BigDecimal latitude,
                                 @RequestParam(required = false) BigDecimal longitude,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime startTime,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime endTime,
                                 @RequestParam(required = false) BigDecimal estimatedCost,
                                 @RequestParam(required = false) String details,
                                 @RequestParam(required = false) Integer returnDay,
                                 @RequestParam(required = false) String returnMode,
                                 Authentication auth,
                                 RedirectAttributes flash) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            savePlaceCacheIfPresent(placeId, placeName, address, latitude, longitude);

            ActivityForm form = new ActivityForm();
            form.setPlaceId(placeId);
            form.setPlaceName(placeName);
            form.setAddress(address);
            form.setLatitude(latitude);
            form.setLongitude(longitude);
            form.setStartTime(startTime);
            form.setEndTime(endTime);
            form.setEstimatedCost(estimatedCost);
            form.setDetails(details);

            itineraryService.addActivity(tripId, dayId, userId, form);
            flash.addFlashAttribute("successMessage", "Đã thêm địa điểm \"" + placeName.trim() + "\" vào lịch trình.");
        } catch (ItineraryRuleException | PlaceRuleException e) {
            flash.addFlashAttribute("errorMessage", e.getMessage());
        }
        if (returnDay != null) {
            String modeSuffix = (returnMode != null && !returnMode.isBlank()) ? "&mode=" + returnMode.trim() : "";
            return "redirect:/itineraries/" + tripId + "/route?day=" + returnDay + modeSuffix;
        }
        return "redirect:/itineraries/" + tripId;
    }

    private void populateEditableItineraries(Model model, Authentication auth, Long tripId, Long dayId) {
        model.addAttribute("selectedTripId", tripId);
        model.addAttribute("selectedDayId", dayId);
        if (auth == null || itineraryService == null || currentUserService == null) {
            model.addAttribute("editableTrips", List.of());
            return;
        }
        try {
            Long userId = currentUserService.requireUserId(auth.getName());
            List<ItinerarySummary> summaries = itineraryService.listMine(userId);
            List<EditableTripOption> options = new ArrayList<>();
            for (ItinerarySummary s : summaries) {
                if (!s.owner() || s.status() == TripStatus.COMPLETED) {
                    continue;
                }
                ItineraryView v = itineraryService.view(s.id(), userId);
                List<DayOption> dayOptions = v.days().stream()
                        .map(d -> new DayOption(d.id(), d.dayNumber(), d.date()))
                        .toList();
                options.add(new EditableTripOption(v.id(), v.title(), v.destination(), dayOptions));
            }
            model.addAttribute("editableTrips", options);
        } catch (RuntimeException ignored) {
            model.addAttribute("editableTrips", List.of());
        }
    }

    private void savePlaceCacheIfPresent(String googlePlaceId, String name, String address,
                                         BigDecimal latitude, BigDecimal longitude) {
        if (placeRepository == null || googlePlaceId == null || googlePlaceId.isBlank()
                || latitude == null || longitude == null || name == null || name.isBlank()) {
            return;
        }
        Place place = placeRepository.findByGooglePlaceId(googlePlaceId.trim())
                .orElseGet(() -> new Place(googlePlaceId.trim(), PlaceSource.GOOGLE, name.trim()));
        place.setName(name.trim());
        place.setAddress(address == null || address.isBlank() ? null : address.trim());
        place.setLatitude(latitude.setScale(7, RoundingMode.HALF_UP));
        place.setLongitude(longitude.setScale(7, RoundingMode.HALF_UP));
        placeRepository.save(place);
    }

    public record EditableTripOption(Long tripId, String title, String destination, List<DayOption> days) {
    }

    public record DayOption(Long dayId, int dayNumber, LocalDate date) {
    }
}
