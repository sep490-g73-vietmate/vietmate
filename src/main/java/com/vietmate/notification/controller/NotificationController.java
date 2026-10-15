package com.vietmate.notification.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the notification module (SCR-36). Owner: Ánh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class NotificationController {

    /** SCR-36 Notification Center – UC76. TODO: load the view data and add the POST handlers. */
    @GetMapping("/notifications")
    public String notifications() {
        return "notification/notifications";
    }
}
