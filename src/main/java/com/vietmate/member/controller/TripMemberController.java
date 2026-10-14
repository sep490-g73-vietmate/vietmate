package com.vietmate.member.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the member module (SCR-17, SCR-18, SCR-19). Owner: Bắc.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class TripMemberController {

    /** SCR-17 Members & Roles – UC33, UC35, UC36, UC37, UC41, UC82. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/members")
    public String members(@PathVariable Long tripId) {
        return "member/members";
    }

    /** SCR-18 Respond to Invitation – UC34. TODO: load the view data and add the POST handlers. */
    @GetMapping("/invitations/{token}")
    public String respondInvitation(@PathVariable String token) {
        return "member/respond-invitation";
    }

    /** SCR-19 Publish Trip Settings – UC39, UC40. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/publish")
    public String publishTrip(@PathVariable Long tripId) {
        return "member/publish-trip";
    }
}
