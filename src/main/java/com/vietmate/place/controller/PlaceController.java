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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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
     * Resolves the genuinely nearest place name and address when the user clicks a point on the map.
     * Compares both local DB places (within 65m) and Geoapify nearby POI / reverse-geocode results
     * by exact Haversine distance so a closer POI is never shadowed by a farther one.
     */
    private static final Set<String> MEAL_PLACE_TYPES = Set.of(
            "RESTAURANT", "CAFE", "FOOD", "BAKERY", "BAR", "EATERY", "DINING", "MEAL");
    private static final Set<String> LODGING_PLACE_TYPES = Set.of(
            "HOTEL", "HOMESTAY", "RESORT", "HOSTEL", "MOTEL", "LODGING",
            "GUESTHOUSE", "GUEST_HOUSE", "VILLA", "APARTMENT", "STAY");
    private static final List<String> MEAL_NAME_KEYWORDS = List.of(
            "nhà hàng", "quán ăn", "quán ", "phở", "bún", "cơm", "lẩu", "nướng", "bánh",
            "hải sản", "ẩm thực", "cà phê", "cafe", "coffee", "trà sữa", "trà chanh", "chay",
            "buffet", "bistro", "restaurant", "eatery", "kitchen", "grill", "bbq", "sushi",
            "pizza", "bakery", "hủ tiếu", "mì ", "cháo", "gỏi", "ốc ", "nem ", "xôi", "chè ",
            "bò né", "bò tơ", "gà nướng", "vịt quay", "dimsum", "steak", "pub", "ăn vặt",
            "tiệm bánh", "food");
    private static final List<String> LODGING_NAME_KEYWORDS = List.of(
            "khách sạn", "nhà nghỉ", "homestay", "home stay", "resort", "hostel", "motel",
            "villa", "biệt thự", "lodge", "bungalow", "hotel", "inn", "suites", "suite",
            "retreat", "glamping", "farmstay", "lưu trú", "nhà khách", "khách xá",
            "căn hộ dịch vụ", "serviced apartment", "guesthouse", "guest house");

    @GetMapping("/places/nearest")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getNearestPlace(
            @RequestParam double lat,
            @RequestParam double lon,
            @RequestParam(required = false) String category) {
        LatLng target = new LatLng(lat, lon);

        Place localNearest = null;
        double localMinKm = Double.MAX_VALUE;
        if (placeRepository != null) {
            try {
                for (Place p : placeRepository.findAll()) {
                    if (p.getLatitude() != null && p.getLongitude() != null && p.getName() != null && !p.getName().isBlank()) {
                        double d = target.haversineKm(new LatLng(p.getLatitude().doubleValue(), p.getLongitude().doubleValue()));
                        if (d < localMinKm && d <= 0.065) {
                            localMinKm = d;
                            localNearest = p;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        PlaceInfo remoteNearest = null;
        double remoteKm = Double.MAX_VALUE;
        if (placesClient != null) {
            try {
                Optional<PlaceInfo> rev = placesClient.reverseGeocode(lat, lon);
                if (rev.isPresent()) {
                    remoteNearest = rev.get();
                    if (remoteNearest.location() != null) {
                        remoteKm = target.haversineKm(remoteNearest.location());
                    }
                }
            } catch (Exception ignored) {}
        }

        if (localNearest != null && (remoteNearest == null || localMinKm < remoteKm)) {
            int meters = (int) Math.round(localMinKm * 1000.0);
            String placeType = localNearest.getPlaceType() != null ? localNearest.getPlaceType() : "";
            return ResponseEntity.ok(buildNearestResponse(
                    localNearest.getName(),
                    localNearest.getAddress() != null ? localNearest.getAddress() : "",
                    localNearest.getGooglePlaceId() != null ? localNearest.getGooglePlaceId() : "",
                    lat, lon, meters, placeType, List.of(), category));
        }

        if (remoteNearest != null) {
            int meters = remoteKm < 10.0 ? (int) Math.round(remoteKm * 1000.0) : 0;
            String name = remoteNearest.name() != null ? remoteNearest.name() : "Điểm đã chấm trên bản đồ";
            String placeType = remoteNearest.categories().isEmpty() ? "" : String.join(",", remoteNearest.categories());
            return ResponseEntity.ok(buildNearestResponse(
                    name,
                    remoteNearest.address() != null ? remoteNearest.address() : "",
                    remoteNearest.placeId() != null ? remoteNearest.placeId() : "",
                    lat, lon, meters, placeType, remoteNearest.categories(), category));
        }

        return ResponseEntity.ok(buildNearestResponse(
                "Điểm đã chọn (" + String.format(Locale.US, "%.4f, %.4f", lat, lon) + ")",
                "", "", lat, lon, 0, "", List.of(), category));
    }

    static Map<String, Object> buildNearestResponse(String name, String address, String placeId,
                                                    double lat, double lon, int distanceMeters,
                                                    String placeType, List<String> geoCategories,
                                                    String expectedCategory) {
        boolean matched = matchesExpectedCategory(expectedCategory, placeType, geoCategories, name);
        boolean otherKind = !matched && distanceMeters <= SAME_SPOT_METERS && isKnownOtherKind(placeType, geoCategories, name);
        String message = matched ? "" : otherKind ? categoryMismatchMessage(expectedCategory, name)
                : unknownPlaceMessage(expectedCategory);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("address", address);
        body.put("placeId", placeId);
        body.put("latitude", lat);
        body.put("longitude", lon);
        body.put("distanceMeters", distanceMeters);
        body.put("placeType", placeType != null ? placeType : "");
        body.put("categoryMatched", matched);
        body.put("categoryBlocked", otherKind);
        body.put("categoryMessage", message);
        return body;
    }

    /**
     * Verifies whether a map-picked place matches the requested slot category ({@code MEAL} or {@code LODGING}).
     * Checks local DB {@code placeType} and Geoapify {@code categories} first; falls back to place-name keywords only
     * when no conflicting category is known.
     */
    static boolean matchesExpectedCategory(String expectedCategory, String localPlaceType,
                                           List<String> geoCategories, String name) {
        if (expectedCategory == null || expectedCategory.isBlank()) {
            return true;
        }
        String cat = expectedCategory.trim().toUpperCase(Locale.ROOT);
        if (!"MEAL".equals(cat) && !"LODGING".equals(cat)) {
            return true;
        }
        if (isUnnamedMapPoint(name)) {
            return false;
        }

        boolean wantMeal = "MEAL".equals(cat);
        String pt = localPlaceType == null ? "" : localPlaceType.trim().toUpperCase(Locale.ROOT);
        List<String> geos = geoCategories == null ? List.of() : geoCategories;

        if (!pt.isEmpty() && !pt.contains(",") && !pt.contains(".")) {
            return wantMeal ? MEAL_PLACE_TYPES.contains(pt) : LODGING_PLACE_TYPES.contains(pt);
        }

        boolean hasSpecificGeo = false;
        for (String raw : geos) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String g = raw.trim().toLowerCase(Locale.ROOT);
            if (wantMeal && (g.equals("catering") || g.startsWith("catering.")
                    || g.equals("commercial.food_and_drink.bakery"))) {
                return true;
            }
            if (!wantMeal && (g.equals("accommodation") || g.startsWith("accommodation.")
                    || g.equals("camping") || g.startsWith("camping."))) {
                return true;
            }
            if (isSpecificKind(g)) {
                hasSpecificGeo = true;
            }
        }
        if (hasSpecificGeo) {
            return false;
        }

        String normName = name.trim().toLowerCase(Locale.ROOT);
        List<String> keywords = wantMeal ? MEAL_NAME_KEYWORDS : LODGING_NAME_KEYWORDS;
        for (String kw : keywords) {
            if (normName.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /** A pin this close to a known place is on that place; farther away it is only a neighbour. */
    private static final int SAME_SPOT_METERS = 25;

    /**
     * True when the map knows that the place is something else (a sight, a shop, a hotel for a meal card). A point
     * without a name or a kind may well be a small restaurant that nobody has drawn on the map yet.
     */
    static boolean isKnownOtherKind(String placeType, List<String> geoCategories, String name) {
        if (isUnnamedMapPoint(name)) {
            return false;
        }
        if (geoCategories != null && !geoCategories.isEmpty()) {
            return geoCategories.stream().filter(c -> c != null && !c.isBlank())
                    .map(c -> c.trim().toLowerCase(Locale.ROOT)).anyMatch(PlaceController::isSpecificKind);
        }
        return placeType != null && !placeType.isBlank();
    }

    private static boolean isSpecificKind(String geoCategory) {
        return !geoCategory.equals("building") && !geoCategory.startsWith("building.")
                && !geoCategory.equals("amenity") && !geoCategory.equals("populated_place")
                && !geoCategory.startsWith("administrative");
    }

    private static String unknownPlaceMessage(String expectedCategory) {
        return "Bản đồ chưa có thông tin về " + ("LODGING".equalsIgnoreCase(expectedCategory) ? "chỗ nghỉ" : "quán ăn")
                + " ở vị trí này. Bạn vẫn lưu được: hãy tự nhập tên và kiểm tra lại vị trí ghim.";
    }

    private static boolean isUnnamedMapPoint(String name) {
        if (name == null || name.isBlank()) {
            return true;
        }
        String trimmed = name.trim();
        return trimmed.startsWith("Điểm trên ") || trimmed.startsWith("Điểm đã ");
    }

    private static String categoryMismatchMessage(String expectedCategory, String name) {
        boolean lodging = "LODGING".equalsIgnoreCase(expectedCategory);
        String label = lodging ? "khách sạn / nhà nghỉ / homestay" : "quán ăn / nhà hàng";
        return "Địa điểm \"" + name.trim() + "\" không phải " + label + ". "
                + "Hãy ghim đúng " + (lodging ? "chỗ nghỉ" : "quán ăn") + " trên bản đồ hoặc bấm \"Bỏ ghim\" để tự nhập.";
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
