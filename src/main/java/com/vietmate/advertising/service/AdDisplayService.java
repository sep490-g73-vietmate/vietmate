package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.core.io.Resource;

import java.util.List;
import java.util.Optional;

/** Showing banners and charging valid clicks (BR-30, BR-31). Used by every page with an advertising slot. */
public interface AdDisplayService {

    /** Who looks at the page or clicks; only hashes of the session and the address are stored. */
    record Visitor(String sessionId, String ip, String userAgent, Long userId) {
    }

    /** Where the click goes and how it was counted. */
    record ClickResult(String targetUrl, boolean valid, AdEnums.InvalidReason reason) {
    }

    /**
     * BR-30: up to {@code count} banners of different campaigns for a page, least recently shown first. Each one gets an
     * impression and a signed click link valid 30 minutes.
     *
     * @param province province / city of the page; ignored on the home page
     */
    List<AdViews.ShownBanner> pick(AdEnums.Placement placement, String province, AdEnums.AdPage page, int count, Visitor visitor);

    /** BR-31: records the click, charges it when valid, and always returns the link of the banner; empty for an unknown banner. */
    Optional<ClickResult> click(String token, Visitor visitor);

    /** Image of an approved banner, for everyone. */
    Resource publicImage(Long bannerId);

    /** Province / city of a free-text trip destination. */
    Optional<String> provinceOf(String destination);
}
