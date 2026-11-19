package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Partner side of FE-09, first part (W11-4.1, Tỉnh): SCR-47 Partner Profile – UC133 Register as Partner, UC134 Update
 * Partner Profile – and UC135 View Advertising Prices. Banners (UC136 – UC139) are {@link PartnerBannerService} (Bắc).
 */
public interface PartnerProfileService {

    /** The user's partner profile; empty before UC133. */
    Optional<Partner> profile(Long userId);

    /**
     * UC133: a Traveler becomes a Partner (at most one profile per user, uk_partners_user). The profile starts ACTIVE.
     *
     * @throws AdRuleException when the user already has a profile
     */
    Long register(Long userId, PartnerForm form);

    /**
     * UC134: business name, type, address, phone and contact e-mail. The status (ACTIVE / BLOCKED) is not changed here.
     *
     * @throws AdRuleException when the user is not a partner
     */
    void update(Long userId, PartnerForm form);

    /**
     * UC135 (Partner only, permission matrix): the price of each side in force today, the coming prices and the old ones.
     *
     * @throws AdRuleException when the user is not a partner
     */
    Prices prices(Long userId);

    /**
     * @param current  in force today, one per side (LEFT, RIGHT) that has a price
     * @param upcoming set by the Admin from a later date (UC144), soonest first
     * @param history  older prices, newest first (a running banner keeps the price of the day it was approved)
     */
    record Prices(LocalDate today, List<AdPrice> current, List<AdPrice> upcoming, List<AdPrice> history) {
    }
}
