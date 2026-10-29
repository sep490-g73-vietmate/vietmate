package com.vietmate.common.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the common module (SCR-01). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class HomeController {

    /** SCR-01 Landing Page (coded by Bắc). Static page; its links lead to sign-in, register and the public trip pages. */
    @GetMapping("/")
    public String landing() {
        return "common/landing";
    }
}
