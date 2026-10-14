package com.vietmate.ai.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the ai module (SCR-15). Owner: Tùng.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class AiItineraryController {

    /** SCR-15 Regenerate Section – UC27. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/regenerate")
    public String regenerateSection(@PathVariable Long tripId) {
        return "ai/regenerate-section";
    }
}
