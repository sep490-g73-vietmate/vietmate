package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.BannerInput;
import com.vietmate.advertising.dto.CampaignForm;
import com.vietmate.advertising.dto.DisputeForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.*;
import com.vietmate.advertising.service.impl.AdSelector;
import com.vietmate.advertising.service.impl.CampaignServiceImpl;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.place.service.PlaceStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC136 – UC139, UC153 (BR-29, BR-32, MSG108, MSG109, MSG112). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CampaignServiceImplTest {

    private static final Long USER = 3L;

    @Mock PartnerService partnerService;
    @Mock AdCampaignRepository campaigns;
    @Mock AdBannerRepository banners;
    @Mock AdPriceRepository prices;
    @Mock AdClickRepository clicks;
    @Mock AdClickDisputeRepository disputes;
    @Mock AdStatsQuery stats;
    @Mock AdSelector selector;
    @Mock FileStorageService files;
    @Mock PlaceStatsService places;

    private CampaignServiceImpl service;
    private Partner partner;
    private final MockMultipartFile image = new MockMultipartFile("images", "b.png", "image/png", new byte[]{1, 2});

    @BeforeEach
    void setUp() {
        service = new CampaignServiceImpl(partnerService, campaigns, banners, prices, clicks, disputes, stats, selector, files, places, clock());
        partner = partner(1, USER, 100_000);
        when(partnerService.require(USER)).thenReturn(partner);
        when(places.provinces()).thenReturn(List.of("Hà Giang", "Lâm Đồng"));
        when(campaigns.save(any())).thenAnswer(i -> { AdCampaign c = i.getArgument(0); if (c.getId() == null) c.setId(5L); return c; });
        when(files.store(any(), anyString(), any())).thenReturn(new StoredFile("banners/x.png", "b.png", "image/png", 2));
    }

    private CampaignForm form(long daily, Long total) {
        CampaignForm f = new CampaignForm();
        f.setName("Mùa săn mây");
        f.setPlacement(AdEnums.Placement.PROVINCE);
        f.setTargetProvince("Lâm Đồng");
        f.setStartDate(TODAY);
        f.setDailyBudget(BigDecimal.valueOf(daily));
        f.setTotalBudget(total == null ? null : BigDecimal.valueOf(total));
        return f;
    }

    private List<BannerInput> oneBanner() {
        return List.of(new BannerInput("Ưu đãi nhóm", "https://phonui.example.com", image));
    }

    @Test
    void createSavesAPendingCampaignWithItsBanners() {
        Long id = service.create(USER, form(30_000, 300_000L), oneBanner());
        assertThat(id).isEqualTo(5L);
        verify(banners).save(argThat(b -> b.getCampaignId() == 5L && b.getStatus() == BannerStatus.PENDING));
        verify(files).store(eq(image), eq("banners"), eq(AdRules.BANNER_IMAGE));
    }

    @Test
    void aPartnerWaitingForTheDocumentCheckCannotCreateACampaign() {
        partner.setVerificationStatus(AdEnums.PartnerVerification.PENDING);
        assertThatThrownBy(() -> service.create(USER, form(30_000, 300_000L), oneBanner())).hasMessage(AdRules.MSG116);
        verify(campaigns, never()).save(any());
    }

    @Test
    void budgetsFollowMsg108() {
        assertThatThrownBy(() -> service.create(USER, form(19_999, null), oneBanner())).hasMessage(AdRules.MSG108);
        assertThatThrownBy(() -> service.create(USER, form(30_000, 20_000L), oneBanner())).hasMessage(AdRules.MSG108);
    }

    @Test
    void bannerRulesAndTargets() {
        assertThatThrownBy(() -> service.create(USER, form(30_000, null), List.of())).isInstanceOf(AdRuleException.class);
        assertThatThrownBy(() -> service.create(USER, form(30_000, null),
                List.of(new BannerInput("X", "https://vietmate.vn/a", image)))).hasMessageContaining("VietMate");
        assertThatThrownBy(() -> service.create(USER, form(30_000, null),
                List.of(new BannerInput("X".repeat(61), "https://a.vn", image)))).hasMessageContaining("60");
        CampaignForm home = form(30_000, null);
        home.setPlacement(AdEnums.Placement.HOME);
        assertThatThrownBy(() -> service.create(USER, home, oneBanner())).hasMessageContaining("toàn quốc");
        CampaignForm past = form(30_000, null);
        past.setStartDate(TODAY.minusDays(1));
        assertThatThrownBy(() -> service.create(USER, past, oneBanner())).hasMessageContaining("hôm nay");
    }

    @Test
    void lockedPartnerCannotCreate() {
        partner.setStatus(AdEnums.PartnerStatus.LOCKED);
        assertThatThrownBy(() -> service.create(USER, form(30_000, null), oneBanner())).hasMessage(AdRules.MSG109);
    }

    private AdCampaign own(CampaignStatus status) {
        AdCampaign c = campaign(5, 1, status);
        when(campaigns.findById(5L)).thenReturn(Optional.of(c));
        return c;
    }

    @Test
    void pauseResumeCancelAndOtherPartners() {
        AdCampaign c = own(CampaignStatus.ACTIVE);
        service.pause(USER, 5L);
        assertThat(c.getStatus()).isEqualTo(CampaignStatus.PAUSED);
        service.resume(USER, 5L);
        assertThat(c.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
        service.cancel(USER, 5L);
        assertThat(c.getStatus()).isEqualTo(CampaignStatus.CANCELLED);
        c.setPartnerId(2L);
        assertThatThrownBy(() -> service.pause(USER, 5L)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void extendingAnEndedCampaignRunsItAgain() {
        AdCampaign c = own(CampaignStatus.ENDED);
        CampaignForm f = form(30_000, null);
        f.setStartDate(c.getStartDate());
        f.setEndDate(TODAY.plusDays(10));
        service.update(USER, 5L, f);
        assertThat(c.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
    }

    @Test
    void editingAnApprovedBannerWaitsForReview() {
        own(CampaignStatus.ACTIVE);
        AdBanner b = banner(7, 5, BannerStatus.APPROVED);
        when(banners.findById(7L)).thenReturn(Optional.of(b));
        service.editBanner(USER, 5L, 7L, new BannerInput("Tiêu đề mới", "https://partner.example.com/7", null));
        assertThat(b.getTitle()).isEqualTo("Banner 7");
        assertThat(b.isHasPendingChange()).isTrue();
        assertThat(b.getPendingTitle()).isEqualTo("Tiêu đề mới");
    }

    @Test
    void theLastBannerCannotBeRemoved() {
        own(CampaignStatus.ACTIVE);
        when(banners.findById(7L)).thenReturn(Optional.of(banner(7, 5, BannerStatus.APPROVED)));
        when(banners.countByCampaignIdAndStatusNot(5L, BannerStatus.REMOVED)).thenReturn(1L);
        assertThatThrownBy(() -> service.removeBanner(USER, 5L, 7L)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void disputesOnlyWithin7DaysAndWithCharges() {
        own(CampaignStatus.ACTIVE);
        DisputeForm f = new DisputeForm();
        f.setFromDate(TODAY.minusDays(8));
        f.setToDate(TODAY);
        f.setContent("Sai");
        assertThatThrownBy(() -> service.dispute(USER, 5L, f)).hasMessage(AdRules.MSG112);
        f.setFromDate(TODAY.minusDays(1));
        when(clicks.chargedBetween(eq(5L), any(), any())).thenReturn(BigDecimal.ZERO);
        assertThatThrownBy(() -> service.dispute(USER, 5L, f)).isInstanceOf(AdRuleException.class);
        when(clicks.chargedBetween(eq(5L), any(), any())).thenReturn(BigDecimal.valueOf(3000));
        service.dispute(USER, 5L, f);
        verify(disputes).save(argThat(d -> d.getChargedAmount().intValue() == 3000));
    }
}
