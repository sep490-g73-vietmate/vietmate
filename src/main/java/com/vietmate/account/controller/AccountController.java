package com.vietmate.account.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the account module (SCR-02, SCR-03, SCR-04, SCR-05, SCR-06). Owner: Long.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class AccountController {

    /** SCR-02 Account Registration – UC01. TODO: load the view data and add the POST handlers. */
    @GetMapping("/register")
    public String register() {
        return "account/register";
    }

    /** SCR-03 Email Verification – UC02. TODO: load the view data and add the POST handlers. */
    @GetMapping("/verify-email")
    public String verifyEmail() {
        return "account/verify-email";
    }

    /** SCR-04 Sign In – UC03, UC04. TODO: load the view data and add the POST handlers. */
    @GetMapping("/sign-in")
    public String signIn() {
        return "account/sign-in";
    }

    /** SCR-05 Forgot / Reset Password – UC05. TODO: load the view data and add the POST handlers. */
    @GetMapping("/reset-password")
    public String resetPassword() {
        return "account/reset-password";
    }

    /** SCR-06 Change Password – UC06. TODO: load the view data and add the POST handlers. */
    @GetMapping("/account/change-password")
    public String changePassword() {
        return "account/change-password";
    }
}
