package com.vietmate.advertising.controller;

import com.vietmate.advertising.service.AdDisplayService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.net.URI;
import java.time.Duration;

/** Public side of the banners: the click link (BR-31) and the image of an approved banner. Owner: Bắc. */
@Controller
public class AdDisplayController {

    private final AdDisplayService display;
    private final CurrentUserService currentUser;

    public AdDisplayController(AdDisplayService display, CurrentUserService currentUser) {
        this.display = display;
        this.currentUser = currentUser;
    }

    /** Every click reaches the partner's link, valid or not; only a valid one is charged. */
    @GetMapping("/ads/click/{token}")
    public ResponseEntity<Void> click(@PathVariable String token, HttpServletRequest request, Authentication auth) {
        String target = display.click(token, visitor(request, auth, currentUser)).map(AdDisplayService.ClickResult::targetUrl).orElse("/");
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            target = "/";
        }
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(target))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").header("Referrer-Policy", "origin").build();
    }

    @GetMapping("/ads/banners/{id}/image")
    public ResponseEntity<Resource> image(@PathVariable Long id) {
        Resource r = display.publicImage(id);
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .contentType(MediaTypeFactory.getMediaType(r).orElse(MediaType.APPLICATION_OCTET_STREAM)).body(r);
    }

    static AdDisplayService.Visitor visitor(HttpServletRequest request, Authentication auth, CurrentUserService users) {
        Long userId = null;
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            userId = users.findByEmail(auth.getName()).map(u -> u.id()).orElse(null);
        }
        String ua = request.getHeader(HttpHeaders.USER_AGENT);
        String session;
        try {
            session = request.getSession(true).getId();
        } catch (IllegalStateException e) {
            // Response already committed while a template is rendering: use the address and browser instead
            var existing = request.getSession(false);
            session = existing != null ? existing.getId() : "addr:" + request.getRemoteAddr() + "|" + ua;
        }
        return new AdDisplayService.Visitor(session, request.getRemoteAddr(), ua, userId);
    }
}
