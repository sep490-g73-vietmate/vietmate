package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdPrice;
import org.springframework.core.io.Resource;

import java.math.BigDecimal;
import java.util.List;

/** What the Admin does with advertising (UC144 – UC152, UC154 – UC156). Only Admins may call it. */
public interface AdvertisingAdminService {

    AdViews.Todo todo();

    List<AdPrice> prices();

    List<AdPrice> currentPrices();

    /** UC144: a new price from a date on; old rows stay and earlier clicks keep their price (BR-31). */
    void addPrice(Long adminId, AdPriceForm form);

    List<AdViews.BannerReview> bannersToReview();

    /** UC145: a new banner becomes APPROVED (its campaign ACTIVE the first time); an edit replaces the running content. */
    void approveBanner(Long adminId, Long bannerId);

    /** UC146: a reason is required; an edit is dropped and the old content keeps running. */
    void rejectBanner(Long adminId, Long bannerId, String reason);

    Resource bannerImage(Long bannerId, boolean pendingVersion);

    List<AdViews.TopUpReview> topUpsToReview();

    /** UC147: credits the amount actually received (BR-28); MSG107 when the bank code was already approved. */
    void approveTopUp(Long adminId, Long topUpId, BigDecimal receivedAmount);

    /** UC148. */
    void rejectTopUp(Long adminId, Long topUpId, String reason);

    Resource receipt(Long topUpId);

    List<AdViews.AdminCampaign> campaigns();

    /** UC149 with a reason. */
    void suspendCampaign(Long adminId, Long campaignId, String reason);

    void reinstateCampaign(Long adminId, Long campaignId);

    /** UC151. */
    List<AdViews.PartnerSummary> partners();

    AdViews.PartnerDetail partner(Long partnerId);

    /** UC155: partner profiles whose tax code and business licence wait for the Admin (BR-34). */
    List<Partner> partnersToReview();

    /** UC156 approve: the partner may top up and create campaigns. */
    void approvePartner(Long adminId, Long partnerId);

    /** UC156 reject with a reason; the partner corrects the documents and saves again. */
    void rejectPartner(Long adminId, Long partnerId, String reason);

    /** BR-34: the business licence, shown only to the Admin and the partner. */
    Resource partnerLicence(Long partnerId);

    /** UC152: the partner's ACTIVE and PAUSED campaigns are suspended; the wallet is kept (BR-26). */
    void lockPartner(Long adminId, Long partnerId, String reason);

    /** Campaigns suspended because of the lock run again. */
    void unlockPartner(Long adminId, Long partnerId);

    /** BR-27: a manual adjustment (+ credit, − debit) with a reason; the wallet never goes below 0. */
    void adjustWallet(Long adminId, Long partnerId, BigDecimal amount, String reason);

    List<AdViews.DisputeReview> disputes();

    /** UC154 accept: refund at most the disputed charges, added to the wallet as an adjustment (BR-32). */
    void acceptDispute(Long adminId, Long disputeId, BigDecimal refund, String note);

    void rejectDispute(Long adminId, Long disputeId, String note);

    /** UC150 for the last 3, 6 or 12 months (BR-33). */
    AdViews.Report report(int months);

    String reportCsv(int months);
}
