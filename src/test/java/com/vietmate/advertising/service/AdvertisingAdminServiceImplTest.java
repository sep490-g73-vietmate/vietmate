package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClickDispute;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.*;
import com.vietmate.advertising.service.impl.AdSelector;
import com.vietmate.advertising.service.impl.AdvertisingAdminServiceImpl;
import com.vietmate.advertising.service.impl.WalletLedger;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC145 – UC149, UC152, UC154 – UC156 (BR-26 – BR-28, BR-32, BR-34). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdvertisingAdminServiceImplTest {

    private static final Long ADMIN = 1L;

    @Mock PartnerRepository partners;
    @Mock AdPriceRepository prices;
    @Mock AdCampaignRepository campaigns;
    @Mock AdBannerRepository banners;
    @Mock AdTopUpRepository topUps;
    @Mock AdClickRepository clicks;
    @Mock AdClickDisputeRepository disputes;
    @Mock AdWalletTransactionRepository transactions;
    @Mock AdStatsQuery stats;
    @Mock AdSelector selector;
    @Mock WalletLedger ledger;
    @Mock NotificationService notifications;
    @Mock FileStorageService files;
    @Mock CurrentUserService users;

    private AdvertisingAdminServiceImpl service;
    private Partner partner;
    private AdCampaign campaign;

    @BeforeEach
    void setUp() {
        service = new AdvertisingAdminServiceImpl(partners, prices, campaigns, banners, topUps, clicks, disputes, transactions, stats,
                selector, ledger, notifications, files, users, clock());
        partner = partner(1, 3, 10_000);
        campaign = campaign(5, 1, CampaignStatus.PENDING);
        campaign.setActivatedAt(null);
        when(partners.findById(1L)).thenReturn(Optional.of(partner));
        when(ledger.lock(1L)).thenReturn(partner);
        when(campaigns.findById(5L)).thenReturn(Optional.of(campaign));
    }

    @Test
    void approvingAPartnerOpensTopUpsAndCampaigns() {
        partner.setVerificationStatus(AdEnums.PartnerVerification.PENDING);
        service.approvePartner(ADMIN, 1L);
        assertThat(partner.isApproved()).isTrue();
        assertThat(partner.getReviewedBy()).isEqualTo(ADMIN);
        assertThat(partner.getReviewedAt()).isNotNull();
        verify(notifications).notify(eq(3L), any(), anyString(), anyString(), eq("/wallet"));
        assertThatThrownBy(() -> service.approvePartner(ADMIN, 1L)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void rejectingAPartnerNeedsAReason() {
        partner.setVerificationStatus(AdEnums.PartnerVerification.PENDING);
        assertThatThrownBy(() -> service.rejectPartner(ADMIN, 1L, " ")).isInstanceOf(AdRuleException.class);
        service.rejectPartner(ADMIN, 1L, "Giấy phép không khớp tên doanh nghiệp");
        assertThat(partner.getVerificationStatus()).isEqualTo(AdEnums.PartnerVerification.REJECTED);
        assertThat(partner.getRejectReason()).isEqualTo("Giấy phép không khớp tên doanh nghiệp");
        verify(notifications).notify(eq(3L), any(), anyString(), anyString(), eq("/partner-profile"));
        assertThatThrownBy(() -> service.rejectPartner(ADMIN, 1L, "x")).isInstanceOf(AdRuleException.class);
    }

    @Test
    void approvingTheFirstBannerStartsTheCampaign() {
        AdBanner b = banner(7, 5, BannerStatus.PENDING);
        when(banners.findById(7L)).thenReturn(Optional.of(b));
        service.approveBanner(ADMIN, 7L);
        assertThat(b.getStatus()).isEqualTo(BannerStatus.APPROVED);
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
        assertThat(campaign.getActivatedAt()).isEqualTo(NOW);
        verify(notifications).notify(eq(3L), any(), anyString(), anyString(), eq("/campaigns/5"));
    }

    @Test
    void approvingAnEditReplacesTheRunningContent() {
        AdBanner b = banner(7, 5, BannerStatus.APPROVED);
        b.setHasPendingChange(true);
        b.setPendingTitle("Tiêu đề mới");
        b.setPendingImagePath("banners/new.jpg");
        when(banners.findById(7L)).thenReturn(Optional.of(b));
        service.approveBanner(ADMIN, 7L);
        assertThat(b.getTitle()).isEqualTo("Tiêu đề mới");
        assertThat(b.getImagePath()).isEqualTo("banners/new.jpg");
        assertThat(b.isHasPendingChange()).isFalse();
        verify(files).delete("banners/7.jpg");
    }

    @Test
    void rejectingTheLastBannerRejectsTheCampaignAndNeedsAReason() {
        AdBanner b = banner(7, 5, BannerStatus.PENDING);
        when(banners.findById(7L)).thenReturn(Optional.of(b));
        assertThatThrownBy(() -> service.rejectBanner(ADMIN, 7L, " ")).isInstanceOf(AdRuleException.class);
        when(banners.countByCampaignIdAndStatusIn(eq(5L), any())).thenReturn(0L);
        service.rejectBanner(ADMIN, 7L, "Nội dung sai sự thật");
        assertThat(b.getStatus()).isEqualTo(BannerStatus.REJECTED);
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.REJECTED);
    }

    private AdTopUp reportedTopUp() {
        AdTopUp t = new AdTopUp();
        t.setId(6L);
        t.setPartnerId(1L);
        t.setAmount(BigDecimal.valueOf(300_000));
        t.setTransferCode("VM NAP 000006");
        t.setBankReference("VCB-1");
        t.setReportedAt(NOW);
        when(topUps.findForUpdate(6L)).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void approvingATopUpCreditsTheAmountReceived() {
        AdTopUp t = reportedTopUp();
        service.approveTopUp(ADMIN, 6L, BigDecimal.valueOf(250_000));
        assertThat(t.getStatus()).isEqualTo(AdEnums.TopUpStatus.APPROVED);
        assertThat(t.getApprovedReference()).isEqualTo("VCB-1");
        verify(ledger).post(eq(partner), eq(AdEnums.TransactionType.TOP_UP), eq(BigDecimal.valueOf(250_000)), eq(NOW), any());
    }

    @Test
    void aSecondApprovalOfTheSameTopUpGetsAMessageNotAnError() { // DEF-56
        reportedTopUp();
        service.approveTopUp(ADMIN, 6L, null);
        assertThatThrownBy(() -> service.approveTopUp(ADMIN, 6L, null)).isInstanceOf(AdRuleException.class);
        assertThatThrownBy(() -> service.rejectTopUp(ADMIN, 6L, "Sai số tiền")).isInstanceOf(AdRuleException.class);
        verify(ledger, org.mockito.Mockito.times(1)).post(any(), any(), any(), any(), any());
        verify(topUps, never()).findById(6L);
    }

    @Test
    void aBankCodeIsApprovedOnlyOnce() {
        reportedTopUp();
        when(topUps.existsByApprovedReference("VCB-1")).thenReturn(true);
        assertThatThrownBy(() -> service.approveTopUp(ADMIN, 6L, null)).hasMessage(AdRules.MSG107);
        verify(ledger, never()).post(any(), any(), any(), any(), any());
    }

    @Test
    void lockingSuspendsAndUnlockingRestoresTheCampaigns() {
        AdCampaign active = campaign(8, 1, CampaignStatus.ACTIVE);
        when(campaigns.findByPartnerIdAndStatusIn(eq(1L), any())).thenReturn(List.of(active));
        service.lockPartner(ADMIN, 1L, "Quảng cáo sai sự thật");
        assertThat(partner.getStatus()).isEqualTo(AdEnums.PartnerStatus.LOCKED);
        assertThat(active.getStatus()).isEqualTo(CampaignStatus.SUSPENDED);
        service.unlockPartner(ADMIN, 1L);
        assertThat(partner.isActive()).isTrue();
        assertThat(active.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
    }

    @Test
    void anAdminSuspensionIsNotUndoneByUnlocking() {
        AdCampaign c = campaign(8, 1, CampaignStatus.SUSPENDED);
        c.setSuspendedReason("Kiểm tra nội dung");
        partner.setStatus(AdEnums.PartnerStatus.LOCKED);
        when(campaigns.findByPartnerIdAndStatusIn(eq(1L), any())).thenReturn(List.of(c));
        service.unlockPartner(ADMIN, 1L);
        assertThat(c.getStatus()).isEqualTo(CampaignStatus.SUSPENDED);
    }

    @Test
    void refundCannotExceedTheDisputedCharges() {
        AdClickDispute d = new AdClickDispute();
        d.setId(1L);
        d.setPartnerId(1L);
        d.setCampaignId(5L);
        d.setChargedAmount(BigDecimal.valueOf(3000));
        when(disputes.findById(1L)).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.acceptDispute(ADMIN, 1L, BigDecimal.valueOf(5000), "Hoàn")).hasMessageContaining("BR-32");
        service.acceptDispute(ADMIN, 1L, BigDecimal.valueOf(1500), "Hoàn 1 lượt");
        assertThat(d.getStatus()).isEqualTo(AdEnums.DisputeStatus.ACCEPTED);
        verify(ledger).post(eq(partner), eq(AdEnums.TransactionType.ADJUSTMENT), eq(BigDecimal.valueOf(1500)), eq(NOW), any());
    }

    @Test
    void suspendAndReinstate() {
        campaign.setStatus(CampaignStatus.ACTIVE);
        service.suspendCampaign(ADMIN, 5L, "Vi phạm");
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.SUSPENDED);
        service.reinstateCampaign(ADMIN, 5L);
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
        assertThatThrownBy(() -> service.reinstateCampaign(ADMIN, 5L)).isInstanceOf(AdRuleException.class);
    }
}
