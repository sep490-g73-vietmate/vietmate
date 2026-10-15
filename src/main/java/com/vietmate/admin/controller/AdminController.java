package com.vietmate.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the admin module (SCR-38, SCR-39, SCR-40, SCR-41, SCR-42). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class AdminController {

    /** SCR-38 Admin Dashboard – UC77. TODO: load the view data and add the POST handlers. */
    @GetMapping("/admin")
    public String dashboard() {
        return "admin/dashboard";
    }

    /** SCR-39 User Accounts – UC78, UC84. TODO: load the view data and add the POST handlers. */
    @GetMapping("/admin/users")
    public String users() {
        return "admin/users";
    }

    /** SCR-40 Recommended Trips Management – UC79. TODO: load the view data and add the POST handlers. */
    @GetMapping("/admin/recommended-trips")
    public String recommendedTrips() {
        return "admin/recommended-trips";
    }

    /** SCR-41 Violation Reports – UC80. TODO: load the view data and add the POST handlers. */
    @GetMapping("/admin/reports")
    public String violationReports() {
        return "admin/violation-reports";
    }

    /** SCR-42 Report Categories – UC81. TODO: load the view data and add the POST handlers. */
    @GetMapping("/admin/report-categories")
    public String reportCategories() {
        return "admin/report-categories";
    }
}
