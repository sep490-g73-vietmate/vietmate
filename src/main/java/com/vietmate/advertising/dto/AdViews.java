package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClick;
import com.vietmate.advertising.entity.AdClickDispute;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.entity.AdWalletTransaction;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.service.AdEligibility;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Read models of the advertising pages (FE-09). */
public final class AdViews {

    private AdViews() {
    }

    /** Waiting items for the Admin dashboard. */
    public record Todo(long bannersToReview, long topUpsToReview, long disputesToReview, long partnersToReview) {
    }

    /** A campaign on SCR-48 with the reason it is or is not shown (UC137). */
    public record CampaignRow(AdCampaign campaign, AdEligibility.State state, int banners, int approvedBanners,
                              int pendingBanners, BigDecimal price) {
    }

    /** Impressions, clicks and cost of a day or a banner; CTR = valid clicks / impressions (BR-33). */
    public record Figures(long impressions, long clicks, long validClicks, BigDecimal spend) {

        public static final Figures ZERO = new Figures(0, 0, 0, BigDecimal.ZERO);

        public Figures plus(Figures o) {
            return new Figures(impressions + o.impressions, clicks + o.clicks, validClicks + o.validClicks, spend.add(o.spend));
        }

        public String ctr() {
            return impressions == 0 ? "0%" : BigDecimal.valueOf(validClicks * 100.0 / impressions).setScale(2, RoundingMode.HALF_UP) + "%";
        }

        public BigDecimal costPerClick() {
            return validClicks == 0 ? BigDecimal.ZERO : spend.divide(BigDecimal.valueOf(validClicks), 0, RoundingMode.HALF_UP);
        }

        public long invalidClicks() {
            return clicks - validClicks;
        }
    }

    public record DayFigures(java.time.LocalDate day, Figures figures) {
    }

    public record BannerFigures(AdBanner banner, Figures figures) {
    }

    public record ReasonCount(String reason, long clicks) {
    }

    /** SCR-49 Campaign Statistics (UC140) with the disputes of the campaign (UC153). */
    public record CampaignDetail(AdCampaign campaign, Partner partner, AdEligibility.State state, BigDecimal price,
                                 List<AdBanner> banners, int days, Figures total, List<DayFigures> perDay,
                                 List<BannerFigures> perBanner, List<ReasonCount> invalid, List<AdClickDispute> disputes,
                                 BigDecimal spentToday) {

        public List<DayFigures> perDayAscending() {
            return perDay.reversed();
        }

        public long maxImpressions() {
            return perDay.stream().mapToLong(r -> r.figures().impressions()).max().orElse(0);
        }
    }

    /** SCR-50 Wallet (UC141 – UC143). */
    public record Wallet(Partner partner, BigDecimal cheapestPrice, long clicksLeft, List<AdTopUp> topUps,
                         List<AdWalletTransaction> transactions, Bank bank) {
    }

    /** Bank account the partners transfer to (UC141). */
    public record Bank(String name, String accountNumber, String accountName) {
    }

    /** SCR-52 queue row: a new banner or an edit of an approved banner (UC145, UC146). */
    public record BannerReview(AdBanner banner, AdCampaign campaign, Partner partner) {

        public boolean isEdit() {
            return banner.isHasPendingChange();
        }
    }

    /** SCR-53 queue row (UC147, UC148). */
    public record TopUpReview(AdTopUp topUp, Partner partner, boolean referenceUsed) {
    }

    /** SCR-54 campaigns list row (UC149). */
    public record AdminCampaign(AdCampaign campaign, Partner partner, AdEligibility.State state) {
    }

    /** SCR-56 partners list row (UC151). */
    public record PartnerSummary(Partner partner, long campaigns, long activeCampaigns, BigDecimal spent) {
    }

    /** SCR-56 partner detail (UC151, UC152, adjustments of UC154). */
    public record PartnerDetail(Partner partner, String ownerName, String ownerEmail, List<AdminCampaign> campaigns,
                                List<AdTopUp> topUps, List<AdWalletTransaction> transactions) {
    }

    /** UC154: a dispute with its campaign and the click log of the dates. */
    public record DisputeReview(AdClickDispute dispute, AdCampaign campaign, Partner partner, List<AdClick> clicks) {
    }

    /** One month of UC150 (BR-33). */
    public record Month(String month, BigDecimal charges, BigDecimal refunds, BigDecimal received) {

        public BigDecimal revenue() {
            return charges.subtract(refunds);
        }
    }

    public record Group(String placement, String province, long validClicks, BigDecimal revenue) {
    }

    public record Slot(String placement, String province, long campaigns) {

        public String fill() {
            return campaigns + "/5";
        }
    }

    /** UC150 View Advertising Report. */
    public record Report(int months, List<Month> rows, BigDecimal revenue, BigDecimal received, BigDecimal balancesHeld,
                         List<Group> groups, long clicks, long invalidClicks, List<ReasonCount> invalidReasons,
                         List<Slot> slots, Todo todo, Double bannerWaitHours, Double topUpWaitHours, List<AdPrice> prices) {

        public String invalidRate() {
            return clicks == 0 ? "0%" : BigDecimal.valueOf(invalidClicks * 100.0 / clicks).setScale(1, RoundingMode.HALF_UP) + "%";
        }
    }

    /** A banner put on a page with its click link (BR-30). */
    public record ShownBanner(Long bannerId, String title, String imageUrl, String clickUrl, String businessName) {
    }
}
