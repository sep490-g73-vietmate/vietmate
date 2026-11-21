package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.Partner;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Shared objects of the advertising unit tests; "today" is 19/11/2026 10:00 in Asia/Ho_Chi_Minh. */
public final class AdTestData {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 19, 10, 0);
    public static final LocalDate TODAY = NOW.toLocalDate();
    public static final BigDecimal PRICE = BigDecimal.valueOf(1500);

    private AdTestData() {
    }

    public static AdClock clock() {
        return new AdClock(Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
    }

    public static Partner partner(long id, long userId, long balance) {
        Partner p = new Partner();
        p.setId(id);
        p.setUserId(userId);
        p.setBusinessName("Homestay " + id);
        p.setBusinessType(AdEnums.BusinessType.HOTEL);
        p.setPhoneNumber("0912345678");
        p.setContactEmail("p" + id + "@example.com");
        p.setWalletBalance(BigDecimal.valueOf(balance));
        p.setTaxCode(String.format("%010d", id));
        p.setLicencePath("private/partner-licences/p" + id + ".png");
        p.setVerificationStatus(AdEnums.PartnerVerification.APPROVED);
        return p;
    }

    public static AdCampaign campaign(long id, long partnerId, AdEnums.CampaignStatus status) {
        AdCampaign c = new AdCampaign();
        c.setId(id);
        c.setPartnerId(partnerId);
        c.setName("Chiến dịch " + id);
        c.setPlacement(AdEnums.Placement.PROVINCE);
        c.setTargetProvince("Lâm Đồng");
        c.setStartDate(TODAY.minusDays(1));
        c.setDailyBudget(BigDecimal.valueOf(30000));
        c.setStatus(status);
        c.setActivatedAt(NOW.minusDays(1).plusMinutes(id));
        return c;
    }

    public static AdBanner banner(long id, long campaignId, AdEnums.BannerStatus status) {
        AdBanner b = new AdBanner();
        b.setId(id);
        b.setCampaignId(campaignId);
        b.setTitle("Banner " + id);
        b.setImagePath("banners/" + id + ".jpg");
        b.setTargetUrl("https://partner.example.com/" + id);
        b.setStatus(status);
        return b;
    }
}
