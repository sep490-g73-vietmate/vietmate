package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.dto.BannerInput;
import com.vietmate.advertising.dto.CampaignForm;
import com.vietmate.advertising.dto.DisputeForm;
import com.vietmate.advertising.entity.AdPrice;
import org.springframework.core.io.Resource;

import java.util.List;

/** Partner campaigns: UC135 prices, UC136 create, UC137 list, UC138 edit, UC139 pause / resume / cancel, UC140 statistics, UC153 dispute. */
public interface CampaignService {

    /** UC135: price of one valid click per position today. */
    List<AdPrice> currentPrices();

    List<String> provinces();

    /** UC137 with the display reason of every campaign (BR-30). */
    List<AdViews.CampaignRow> myCampaigns(Long userId);

    /** UC136: the campaign waits for the review of its 1 – 3 banners (BR-29). */
    Long create(Long userId, CampaignForm form, List<BannerInput> banners);

    CampaignForm editForm(Long userId, Long campaignId);

    /** UC138: name, budgets and dates apply at once; position and province only before the first approval. */
    void update(Long userId, Long campaignId, CampaignForm form);

    void pause(Long userId, Long campaignId);

    void resume(Long userId, Long campaignId);

    /** UC139: the money stays in the wallet (BR-27). */
    void cancel(Long userId, Long campaignId);

    /** UC138: a new banner (at most three) waits for review. */
    void addBanner(Long userId, Long campaignId, BannerInput banner);

    /** UC138: an approved banner keeps running its old content until the edit is approved. */
    void editBanner(Long userId, Long campaignId, Long bannerId, BannerInput banner);

    void removeBanner(Long userId, Long campaignId, Long bannerId);

    Resource bannerImage(Long userId, Long bannerId, boolean pendingVersion);

    /** UC140 for the last {@code days} days (7, 30 or 90). */
    AdViews.CampaignDetail detail(Long userId, Long campaignId, int days);

    String statisticsCsv(Long userId, Long campaignId, int days);

    /** UC153: charges of the last 7 days only (BR-32, MSG112). */
    void dispute(Long userId, Long campaignId, DisputeForm form);
}
