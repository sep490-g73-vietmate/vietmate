package com.vietmate.common.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Terms of Use and Partner Terms pages, opened from the consent boxes of the register form (UC001) and the
 * partner form (UC133); guests can read them. Coded by Bắc (Weekly W12-6.2).
 */
@Controller
public class TermsController {

    @GetMapping("/terms")
    public String terms() {
        return "common/terms";
    }

    @GetMapping("/partner-terms")
    public String partnerTerms() {
        return "common/partner-terms";
    }
}
