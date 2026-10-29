package com.vietmate.place.controller;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * SCR-14 Search & Place Details (FE-03). Owner: Tỉnh.
 * Results and details come from Google Places; when Google fails the page shows a message instead of data.
 */
@Controller
public class PlaceController {

    private final PlaceService placeService;
    private final String browserKey;

    public PlaceController(PlaceService placeService, @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this.placeService = placeService;
        this.browserKey = browserKey;
    }

    @GetMapping("/places")
    public String search(@RequestParam(required = false) String q,
                         @RequestParam(required = false) String type,
                         @RequestParam(required = false) Double minRating,
                         @RequestParam(required = false) Boolean openNow,
                         @RequestParam(required = false) Double lat,
                         @RequestParam(required = false) Double lng,
                         Model model) {
        PlaceSearchForm form = new PlaceSearchForm(q, type, minRating, openNow, lat, lng);
        model.addAttribute("form", form);
        model.addAttribute("types", PlaceSearchForm.TYPES);
        model.addAttribute("available", placeService.available());
        model.addAttribute("browserKey", browserKey);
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
    public String details(@PathVariable String placeId, Model model) {
        model.addAttribute("browserKey", browserKey);
        try {
            PlaceDetail place = placeService.details(placeId)
                    .orElseThrow(() -> new NotFoundException("Place " + placeId));
            model.addAttribute("place", place);
        } catch (PlaceRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
        }
        return "place/detail";
    }
}
