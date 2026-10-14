package com.vietmate.account.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the account module (SCR-09). Owner: Long.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class FriendController {

    /** SCR-09 Friend Management – UC11, UC12, UC13. TODO: load the view data and add the POST handlers. */
    @GetMapping("/friends")
    public String friends() {
        return "account/friends";
    }
}
