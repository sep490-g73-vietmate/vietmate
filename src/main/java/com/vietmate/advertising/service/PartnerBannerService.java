package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.BannerForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;

/** Partner side of the banners (UC136 – UC139, BF-05). Owner: Bắc. */
public interface PartnerBannerService {

    /** The partner profile of the user (UC133 is Tỉnh's); empty when the user has not registered as a partner. */
    Optional<Partner> partnerOf(Long userId);

    /** UC135 prices shown next to the form: the current price of each side. */
    List<AdPrice> currentPrices();

    /** Provinces / cities a banner can target (those of the place database). */
    List<String> provinces();

    /** UC137: the partner's banners, newest first. */
    List<AdBanner> myBanners(Long userId);

    /** UC136: a new banner request, PENDING until the Admin reviews it (UC145, UC146). */
    Long submit(Long userId, BannerForm form, MultipartFile image);

    /** The form filled with a banner of the partner (UC138). */
    BannerForm editForm(Long userId, Long bannerId);

    AdBanner banner(Long userId, Long bannerId);

    /**
     * UC138: a PENDING or REJECTED banner is changed directly (a rejected one goes back to review);
     * a RUNNING or PAUSED banner keeps its content until the Admin approves the change, the CPC cap applies at once.
     */
    void edit(Long userId, Long bannerId, BannerForm form, MultipartFile image);

    /** UC139: a banner not yet approved is cancelled free; a running one is charged the full fixed fee of the current cycle. */
    void cancel(Long userId, Long bannerId);

    /** The partner's own banner image (current or the pending version). */
    Resource image(Long userId, Long bannerId, boolean pendingVersion);
}
