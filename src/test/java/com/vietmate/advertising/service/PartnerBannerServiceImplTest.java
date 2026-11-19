package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.BannerForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.PartnerStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdEnums.StatementStatus;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.PartnerBannerServiceImpl;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.place.service.PlaceStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** UC136 submit, UC137 my banners, UC138 edit, UC139 cancel (BF-05). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerBannerServiceImplTest {

    private static final Long USER = 5L;
    private static final Long OTHER = 6L;

    @Mock PartnerRepository partners;
    @Mock AdBannerRepository banners;
    @Mock AdPriceRepository prices;
    @Mock AdStatementRepository statements;
    @Mock FileStorageService files;
    @Mock PlaceStatsService placeStats;

    private PartnerBannerServiceImpl service;
    private Partner partner;
    private final MockMultipartFile image = new MockMultipartFile("image", "b.jpg", "image/jpeg", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() {
        service = new PartnerBannerServiceImpl(partners, banners, prices, statements, files, placeStats, Optional.empty());
        partner = new Partner();
        partner.setId(1L);
        partner.setUserId(USER);
        partner.setBusinessName("Homestay Phố Núi");
        when(partners.findByUserId(USER)).thenReturn(Optional.of(partner));
        when(placeStats.stats(anyInt())).thenReturn(new PlaceStatsService.Stats(10, 2,
                List.of(new PlaceStatsService.ProvinceCount("Lâm Đồng", 6), new PlaceStatsService.ProvinceCount("Đà Nẵng", 4))));
        when(files.store(any(), eq("banners"), eq(FileRules.IMAGE_5MB)))
                .thenReturn(new StoredFile("banners/new.jpg", "b.jpg", "image/jpeg", 3));
        when(banners.save(any())).thenAnswer(i -> { AdBanner b = i.getArgument(0); b.setId(9L); return b; });
    }

    @Test
    void aPartnerSubmitsABannerForAProvinceAndItWaitsForReview() {
        Long id = service.submit(USER, form("Lâm Đồng"), image);

        assertThat(id).isEqualTo(9L);
        ArgumentCaptor<AdBanner> saved = ArgumentCaptor.forClass(AdBanner.class);
        verify(banners).save(saved.capture());
        AdBanner b = saved.getValue();
        assertThat(b.getStatus()).isEqualTo(BannerStatus.PENDING);
        assertThat(b.getTargetProvince()).isEqualTo("Lâm Đồng");
        assertThat(b.getImagePath()).isEqualTo("banners/new.jpg");
        assertThat(b.getTermsAcceptedAt()).isNotNull();
        assertThat(b.getFixedFee()).isNull();
    }

    @Test
    void anEmptyProvinceMeansNationwideAndAnUnknownOneIsRefused() {
        service.submit(USER, form("  "), image);
        verify(banners).save(argThat(b -> b.getTargetProvince() == null));

        assertThatThrownBy(() -> service.submit(USER, form("Atlantis"), image)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void submittingNeedsAPartnerProfileTheTermsAnImageAndNoOverdueStatement() {
        when(partners.findByUserId(OTHER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.submit(OTHER, form(null), image)).isInstanceOf(AdRuleException.class).hasMessageContaining("đối tác");

        BannerForm noTerms = form(null);
        noTerms.setAcceptTerms(false);
        assertThatThrownBy(() -> service.submit(USER, noTerms, image)).isInstanceOf(AdRuleException.class).hasMessageContaining("điều khoản");

        assertThatThrownBy(() -> service.submit(USER, form(null), null)).isInstanceOf(AdRuleException.class).hasMessageContaining("ảnh");

        partner.setStatus(PartnerStatus.BLOCKED);
        assertThatThrownBy(() -> service.submit(USER, form(null), image)).isInstanceOf(AdRuleException.class).hasMessageContaining("quá hạn");
        verify(banners, never()).save(any());
    }

    @Test
    void editingARejectedBannerSendsItBackForReview() {
        AdBanner b = banner(BannerStatus.REJECTED);
        b.setRejectReason("Ảnh mờ");

        service.edit(USER, b.getId(), form("Đà Nẵng"), image);

        assertThat(b.getStatus()).isEqualTo(BannerStatus.PENDING);
        assertThat(b.getRejectReason()).isNull();
        assertThat(b.getTargetProvince()).isEqualTo("Đà Nẵng");
        assertThat(b.getImagePath()).isEqualTo("banners/new.jpg");
        verify(files).delete("banners/old.jpg");
    }

    @Test
    void editingARunningBannerKeepsTheOldContentUntilReviewButTheCapAppliesAtOnce() {
        AdBanner b = banner(BannerStatus.RUNNING);
        BannerForm f = form(null);
        f.setTitle("Tiêu đề mới");
        f.setCpcCap(new BigDecimal("300000"));

        service.edit(USER, b.getId(), f, null);

        assertThat(b.getTitle()).isEqualTo("Tiêu đề cũ");
        assertThat(b.isHasPendingChange()).isTrue();
        assertThat(b.getPendingTitle()).isEqualTo("Tiêu đề mới");
        assertThat(b.getCpcCapPerCycle()).isEqualByComparingTo("300000");
        assertThat(b.getStatus()).isEqualTo(BannerStatus.RUNNING);

        BannerForm move = form("Đà Nẵng");
        assertThatThrownBy(() -> service.edit(USER, b.getId(), move, null)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void onlyTheOwnBannersCanBeOpenedAndEndedOnesCannotBeEdited() {
        AdBanner b = banner(BannerStatus.CANCELLED);
        assertThatThrownBy(() -> service.edit(USER, b.getId(), form(null), null)).isInstanceOf(AdRuleException.class);

        b.setPartnerId(2L);
        assertThatThrownBy(() -> service.banner(USER, b.getId())).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void cancellingAPendingBannerIsFreeAndARunningOneClosesTheCycleWithTheFullFixedFee() {
        AdBanner pending = banner(BannerStatus.PENDING);
        service.cancel(USER, pending.getId());
        assertThat(pending.getStatus()).isEqualTo(BannerStatus.CANCELLED);
        verify(statements, never()).findFirstByBannerIdAndStatus(any(), any());

        AdBanner running = banner(BannerStatus.RUNNING);
        running.setId(8L);
        when(banners.findById(8L)).thenReturn(Optional.of(running));
        running.setCpcPrice(new BigDecimal("2000"));
        AdStatement open = AdStatement.open(8L, 2, LocalDateTime.now().minusDays(3), new BigDecimal("300000"));
        open.setValidClicks(10);
        when(statements.findFirstByBannerIdAndStatus(8L, StatementStatus.OPEN)).thenReturn(Optional.of(open));

        service.cancel(USER, 8L);

        assertThat(running.getStatus()).isEqualTo(BannerStatus.CANCELLED);
        assertThat(running.getEndedAt()).isNotNull();
        assertThat(open.getStatus()).isEqualTo(StatementStatus.UNPAID);
        assertThat(open.getTotalAmount()).isEqualByComparingTo("320000");
        assertThat(open.getDueAt()).isNotNull();

        assertThatThrownBy(() -> service.cancel(USER, 8L)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void myBannersAreEmptyWithoutAPartnerProfile() {
        when(partners.findByUserId(OTHER)).thenReturn(Optional.empty());
        assertThat(service.myBanners(OTHER)).isEmpty();
        verify(banners, never()).findByPartnerIdOrderByIdDesc(any());
    }

    private AdBanner banner(BannerStatus status) {
        AdBanner b = new AdBanner();
        b.setId(7L);
        b.setPartnerId(1L);
        b.setPlacement(Placement.LEFT);
        b.setTitle("Tiêu đề cũ");
        b.setTargetUrl("https://phonui.example.com");
        b.setImagePath("banners/old.jpg");
        b.setCpcCapPerCycle(new BigDecimal("200000"));
        b.setStatus(status);
        when(banners.findById(7L)).thenReturn(Optional.of(b));
        return b;
    }

    private static BannerForm form(String province) {
        BannerForm f = new BannerForm();
        f.setPlacement(Placement.LEFT);
        f.setTargetProvince(province);
        f.setTitle("Tiêu đề cũ");
        f.setTargetUrl("https://phonui.example.com");
        f.setCpcCap(new BigDecimal("200000"));
        f.setAcceptTerms(true);
        return f;
    }
}
