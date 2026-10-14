package com.vietmate.place.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the place module (SCR-14). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class PlaceController {

    /** SCR-14 Search & Place Details – UC16, UC17. TODO: load the view data and add the POST handlers. */
    @GetMapping("/places")
    public String placeSearch() {
        return "place/place-search";
    }
}
