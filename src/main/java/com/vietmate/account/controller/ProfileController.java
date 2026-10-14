package com.vietmate.account.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the account module (SCR-07, SCR-08). Owner: Long.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class ProfileController {

    /** SCR-07 Profile & Privacy – UC07, UC09, UC10, UC83. TODO: load the view data and add the POST handlers. */
    @GetMapping("/profile")
    public String myProfile() {
        return "account/my-profile";
    }

    /** SCR-08 Public Profile – UC08. TODO: load the view data and add the POST handlers. */
    @GetMapping("/users/{username}")
    public String publicProfile(@PathVariable String username) {
        return "account/public-profile";
    }
}
