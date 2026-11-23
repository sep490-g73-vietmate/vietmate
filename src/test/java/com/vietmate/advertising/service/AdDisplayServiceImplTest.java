package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClick;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdEnums.InvalidReason;
import com.vietmate.advertising.entity.AdImpression;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdClickRepository;
import com.vietmate.advertising.repository.AdImpressionRepository;
import com.vietmate.advertising.repository.AdStatsQuery;
import com.vietmate.advertising.service.impl.AdDisplayServiceImpl;
import com.vietmate.advertising.service.impl.AdSelector;
import com.vietmate.advertising.service.impl.WalletLedger;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.place.service.PlaceStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** BR-30 picking banners and BR-31 charging valid clicks. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdDisplayServiceImplTest {

    private static final AdDisplayService.Visitor VISITOR = new AdDisplayService.Visitor("s1", "10.0.0.1", "Mozilla/5.0 Chrome", 99L);

    @Mock AdSelector selector;
    @Mock AdBannerRepository banners;
    @Mock AdCampaignRepository campaigns;
    @Mock AdImpressionRepository impressions;
    @Mock AdClickRepository clicks;
    @Mock AdStatsQuery stats;
    @Mock WalletLedger ledger;
    @Mock FileStorageService files;
    @Mock PlaceStatsService places;

    private AdDisplayServiceImpl service;
    private Partner partner;
    private AdCampaign campaign;
    private AdBanner banner;

    @BeforeEach
    void setUp() {
        service = new AdDisplayServiceImpl(selector, banners, campaigns, impressions, clicks, stats, ledger, files, places, clock(), "test-key");
        partner = partner(1, 3, 100_000);
        campaign = campaign(5, 1, CampaignStatus.ACTIVE);
        banner = banner(7, 5, BannerStatus.APPROVED);
        when(banners.findById(7L)).thenReturn(Optional.of(banner));
        when(campaigns.findById(5L)).thenReturn(Optional.of(campaign));
        when(ledger.lock(1L)).thenReturn(partner);
        when(selector.priceOn(any(), any())).thenReturn(PRICE);
        when(clicks.save(any())).thenAnswer(i -> { AdClick c = i.getArgument(0); c.setId(40L); return c; });
        when(impressions.save(any())).thenAnswer(i -> { AdImpression m = i.getArgument(0); m.setId(30L); return m; });
        when(selector.snapshot(any(), any())).thenReturn(new AdSelector.Snapshot(PRICE,
                List.of(new AdSelector.Candidate(campaign, partner, List.of(banner))), Map.of(5L, AdEligibility.State.RUNNING)));
    }

    /** Shows the banner once and returns the token of its click link. */
    private String shownToken() {
        List<AdViews.ShownBanner> shown = service.pick(AdEnums.Placement.PROVINCE, "Lâm Đồng", AdEnums.AdPage.TRIP, 1, VISITOR);
        assertThat(shown).hasSize(1);
        AdImpression imp = new AdImpression(7L, 5L, AdEnums.AdPage.TRIP, "Lâm Đồng", "h", NOW);
        imp.setId(30L);
        when(impressions.findById(30L)).thenReturn(Optional.of(imp));
        return shown.get(0).clickUrl().substring("/ads/click/".length());
    }

    @Test
    void pickRecordsAnImpressionAndASignedLink() {
        List<AdViews.ShownBanner> shown = service.pick(AdEnums.Placement.PROVINCE, "Lâm Đồng", AdEnums.AdPage.TRIP, 2, VISITOR);
        assertThat(shown).singleElement().satisfies(s -> {
            assertThat(s.clickUrl()).startsWith("/ads/click/30-7-");
            assertThat(s.imageUrl()).isEqualTo("/ads/banners/7/image");
        });
        assertThat(banner.getLastShownAt()).isEqualTo(NOW);
        verify(stats).addImpression(5L, 7L, TODAY);
    }

    @Test
    void validClickIsChargedInTheSameTransaction() {
        String token = shownToken();
        AdDisplayService.ClickResult r = service.click(token, VISITOR).orElseThrow();
        assertThat(r.valid()).isTrue();
        assertThat(r.targetUrl()).isEqualTo("https://partner.example.com/7");
        verify(ledger).post(eq(partner), eq(AdEnums.TransactionType.CLICK_CHARGE), eq(PRICE.negate()), eq(NOW), any());
        assertThat(campaign.getSpentTotal()).isEqualByComparingTo(PRICE);
        assertThat(campaign.spentOn(TODAY)).isEqualByComparingTo(PRICE);
        verify(stats).addClick(5L, 7L, TODAY, 1, PRICE);
    }

    private InvalidReason reasonOf(String token, AdDisplayService.Visitor v) {
        AdDisplayService.ClickResult r = service.click(token, v).orElseThrow();
        assertThat(r.valid()).isFalse();
        assertThat(r.targetUrl()).isEqualTo("https://partner.example.com/7");
        verify(ledger, never()).post(any(), any(), any(), any(), any());
        ArgumentCaptor<AdClick> c = ArgumentCaptor.forClass(AdClick.class);
        verify(clicks).save(c.capture());
        assertThat(c.getValue().getChargedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        return c.getValue().getInvalidReason();
    }

    @Test
    void forgedTokenHasNoImpression() {
        shownToken();
        assertThat(reasonOf("30-7-" + NOW.atZone(ZONE).toEpochSecond() + "-0123456789abcdef0123456789abcdef", VISITOR))
                .isEqualTo(InvalidReason.NO_IMPRESSION);
    }

    @Test
    void tokenOlderThan30MinutesHasNoImpression() {
        String token = shownToken();
        AdDisplayServiceImpl later = new AdDisplayServiceImpl(selector, banners, campaigns, impressions, clicks, stats, ledger, files, places,
                new AdClock(java.time.Clock.fixed(NOW.plusMinutes(31).atZone(ZONE).toInstant(), ZONE)), "test-key");
        AdDisplayService.ClickResult r = later.click(token, VISITOR).orElseThrow();
        assertThat(r.reason()).isEqualTo(InvalidReason.NO_IMPRESSION);
    }

    @Test
    void botOwnDuplicateSuspiciousAndNotEligible() {
        String token = shownToken();
        assertThat(reasonOf(token, new AdDisplayService.Visitor("s1", "ip", "curl/8.0", null))).isEqualTo(InvalidReason.BOT);
        reset(clicks); when(clicks.save(any())).thenAnswer(i -> i.getArgument(0));
        assertThat(reasonOf(token, new AdDisplayService.Visitor("s1", "ip", "Mozilla/5.0", 3L))).isEqualTo(InvalidReason.OWN_CLICK);
        reset(clicks); when(clicks.save(any())).thenAnswer(i -> i.getArgument(0));
        when(clicks.existsByCampaignIdAndSessionHashAndClickedAtAfter(eq(5L), anyString(), eq(NOW.minusMinutes(30)))).thenReturn(true);
        assertThat(reasonOf(token, VISITOR)).isEqualTo(InvalidReason.DUPLICATE);
        reset(clicks); when(clicks.save(any())).thenAnswer(i -> i.getArgument(0));
        when(clicks.countByIpHashAndClickedAtAfter(anyString(), eq(NOW.minusHours(1)))).thenReturn(20L);
        assertThat(reasonOf(token, VISITOR)).isEqualTo(InvalidReason.SUSPICIOUS);
        reset(clicks); when(clicks.save(any())).thenAnswer(i -> i.getArgument(0));
        partner.setWalletBalance(BigDecimal.valueOf(1000));
        assertThat(reasonOf(token, VISITOR)).isEqualTo(InvalidReason.NOT_ELIGIBLE);
    }

    @Test
    void unknownBannerOrBrokenTokenGoesNowhere() {
        assertThat(service.click("abc", VISITOR)).isEmpty();
        assertThat(service.click("1-999-1-x", VISITOR)).isEmpty();
    }
}
