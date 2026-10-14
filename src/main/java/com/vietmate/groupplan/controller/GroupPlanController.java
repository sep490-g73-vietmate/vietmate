package com.vietmate.groupplan.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the groupplan module (SCR-27, SCR-28, SCR-29). Owner: Tùng.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class GroupPlanController {

    /** SCR-27 Activity Suggestions – UC54. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/group/suggestions")
    public String activitySuggestions(@PathVariable Long tripId) {
        return "groupplan/activity-suggestions";
    }

    /** SCR-28 Polls & New-Owner Vote – UC55 (UC38 by the member module). TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/group/polls")
    public String polls(@PathVariable Long tripId) {
        return "groupplan/polls";
    }

    /** SCR-29 Checklist & Notes – UC56, UC57. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/group/checklist")
    public String checklistNotes(@PathVariable Long tripId) {
        return "groupplan/checklist-notes";
    }
}
