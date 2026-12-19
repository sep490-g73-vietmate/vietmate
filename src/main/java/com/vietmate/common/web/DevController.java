package com.vietmate.common.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Development only: index of all screens with their module and owner. Remove before the release. */
@Controller
public class DevController {

    @GetMapping("/dev/screens")
    public String screens() {
        return "common/dev-screens";
    }
}