package com.vietmate.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the admin module (SCR-37). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class ReportController {

    /** SCR-37 Report Violation – UC75. TODO: load the view data and add the POST handlers. */
    @GetMapping("/reports/new")
    public String reportViolation() {
        return "admin/report-violation";
    }
}
