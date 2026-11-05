package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.PartnerStatus;
import com.vietmate.advertising.entity.AdEnums.PaymentStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdEnums.StatementStatus;
import com.vietmate.advertising.entity.AdPayment;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPaymentRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdReportQuery;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.AdvertisingAdminServiceImpl;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC144 – UC150: what the Admin does with prices, banners, payments and the revenue report. */
class AdvertisingAdminServiceImplTest {

    private static final Long ADMIN = 1L;
    private static final Long PARTNER_USER = 5L;

    private final PartnerRepository partners = mock(PartnerRepository.class);
    private final AdPriceRepository prices = mock(AdPriceRepository.class);
    private final AdBannerRepository banners = mock(AdBannerRepository.class);
    private final AdStatementRepository statements = mock(AdStatementRepository.class);
    private final AdPaymentRepository payments = mock(AdPaymentRepository.class);
    private final AdReportQuery reports = mock(AdReportQuery.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AdvertisingAdminServiceImpl service = new AdvertisingAdminServiceImpl(partners, prices, banners,
            statements, payments, reports, notifications, mock(FileStorageService.class));

    private Partner partner;
    private AdBanner banner;

    @BeforeEach
    void setUp() {
        partner = new Partner();
        partner.setId(2L);
        partner.setUserId(PARTNER_USER);
        when(partners.findById(2L)).thenReturn(Optional.of(partner));
        banner = new AdBanner();
        banner.setId(10L);
        banner.setPartnerId(2L);
        banner.setPlacement(Placement.LEFT);
        banner.setTitle("Homestay");
        banner.setTargetUrl("https://a.example.com");
        banner.setImagePath("a.jpg");
        when(banners.findById(10L)).thenReturn(Optional.of(banner));
    }

    private void priceInForce() {
        when(prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(eq(Placement.LEFT), any()))
                .thenReturn(Optional.of(new AdPrice(Placement.LEFT, new BigDecimal("300000"), new BigDecimal("2000"), LocalDate.now(), null)));
    }

    private AdPriceForm priceForm(LocalDate from) {
        AdPriceForm form = new AdPriceForm();
        form.setPlacement(Placement.RIGHT);
        form.setFixedFee(new BigDecimal("350000"));
        form.setCpcPrice(new BigDecimal("2500"));
        form.setEffectiveFrom(from);
        return form;
    }

    @Test
    void addPriceKeepsOldRowsAndRecordsTheAdmin() {
        service.addPrice(ADMIN, priceForm(LocalDate.now()));
        ArgumentCaptor<AdPrice> saved = ArgumentCaptor.forClass(AdPrice.class);
        verify(prices).save(saved.capture());
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(ADMIN);
        assertThat(saved.getValue().getFixedFeePerCycle()).isEqualByComparingTo("350000");
    }

    @Test
    void addPriceRefusesAPastDateAndADuplicateDate() {
        assertThatThrownBy(() -> service.addPrice(ADMIN, priceForm(LocalDate.now().minusDays(1)))).isInstanceOf(AdRuleException.class);
        LocalDate next = LocalDate.now().plusDays(3);
        when(prices.existsByPlacementAndEffectiveFrom(Placement.RIGHT, next)).thenReturn(true);
        assertThatThrownBy(() -> service.addPrice(ADMIN, priceForm(next))).isInstanceOf(AdRuleException.class);
        verify(prices, never()).save(any());
    }

    @Test
    void approvingANewBannerCopiesThePriceAndOpensCycleOne() {
        priceInForce();
        service.approveBanner(ADMIN, 10L);

        assertThat(banner.getStatus()).isEqualTo(BannerStatus.RUNNING);
        assertThat(banner.getFixedFee()).isEqualByComparingTo("300000");
        assertThat(banner.getCpcPrice()).isEqualByComparingTo("2000");
        assertThat(banner.getApprovedAt()).isNotNull();
        assertThat(banner.getReviewedBy()).isEqualTo(ADMIN);
        ArgumentCaptor<AdStatement> cycle = ArgumentCaptor.forClass(AdStatement.class);
        verify(statements).save(cycle.capture());
        assertThat(cycle.getValue().getCycleNo()).isEqualTo(1);
        assertThat(cycle.getValue().getStatus()).isEqualTo(StatementStatus.OPEN);
        assertThat(cycle.getValue().getTotalAmount()).isEqualByComparingTo("300000");
        assertThat(cycle.getValue().getCycleEnd()).isEqualTo(cycle.getValue().getCycleStart().plusDays(30));
        verify(notifications).notify(eq(PARTNER_USER), eq(NotificationType.BANNER), anyString(), anyString(), any());
    }

    @Test
    void approvalIsRefusedWhenTheSideIsFullThePartnerIsBlockedOrThereIsNoPrice() {
        when(prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.approveBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class).hasMessageContaining("bảng giá");

        when(banners.countByPlacementAndStatus(Placement.LEFT, BannerStatus.RUNNING)).thenReturn(5L);
        assertThatThrownBy(() -> service.approveBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class).hasMessageContaining("đủ 5");

        partner.setStatus(PartnerStatus.BLOCKED);
        assertThatThrownBy(() -> service.approveBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class).hasMessageContaining("quá hạn");
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.PENDING);
        verify(statements, never()).save(any());
    }

    @Test
    void approvingAnEditReplacesTheContentWithoutANewCycle() {
        banner.setStatus(BannerStatus.RUNNING);
        banner.setHasPendingChange(true);
        banner.setPendingTitle("Mới");
        banner.setPendingTargetUrl("https://b.example.com");

        service.approveBanner(ADMIN, 10L);

        assertThat(banner.getTitle()).isEqualTo("Mới");
        assertThat(banner.getTargetUrl()).isEqualTo("https://b.example.com");
        assertThat(banner.getImagePath()).isEqualTo("a.jpg");
        assertThat(banner.isHasPendingChange()).isFalse();
        verify(statements, never()).save(any());
    }

    @Test
    void rejectingNeedsAReason() {
        assertThatThrownBy(() -> service.rejectBanner(ADMIN, 10L, "  ")).isInstanceOf(AdRuleException.class);
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.PENDING);
    }

    @Test
    void rejectingANewBannerAndAnEdit() {
        service.rejectBanner(ADMIN, 10L, "Ảnh mờ");
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.REJECTED);
        assertThat(banner.getRejectReason()).isEqualTo("Ảnh mờ");

        banner.setStatus(BannerStatus.RUNNING);
        banner.setHasPendingChange(true);
        banner.setPendingTitle("Mới");
        service.rejectBanner(ADMIN, 10L, "Sai link");
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.RUNNING);
        assertThat(banner.getTitle()).isEqualTo("Homestay");
        assertThat(banner.isHasPendingChange()).isFalse();
    }

    @Test
    void aBannerNoLongerWaitingCannotBeReviewed() {
        banner.setStatus(BannerStatus.REJECTED);
        assertThatThrownBy(() -> service.approveBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class);
        assertThatThrownBy(() -> service.rejectBanner(ADMIN, 10L, "x")).isInstanceOf(AdRuleException.class);
    }

    private AdStatement statementDue(String total) {
        AdStatement s = AdStatement.open(10L, 1, LocalDateTime.now().minusDays(40), new BigDecimal(total));
        s.setId(20L);
        s.close(LocalDateTime.now().minusDays(10), BigDecimal.ZERO, null);
        when(statements.findById(20L)).thenReturn(Optional.of(s));
        return s;
    }

    private AdPayment pendingPayment(String amount) {
        AdPayment p = new AdPayment();
        p.setId(30L);
        p.setStatementId(20L);
        p.setAmount(new BigDecimal(amount));
        when(payments.findById(30L)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void approvingAPaymentPaysTheStatementAndUnblocksAPartnerWithNoOtherDebt() {
        AdStatement s = statementDue("390000");
        s.setStatus(StatementStatus.OVERDUE);
        AdPayment p = pendingPayment("390000");
        partner.setStatus(PartnerStatus.BLOCKED);
        when(statements.countOfPartner(eq(2L), any())).thenReturn(0L);

        service.approvePayment(ADMIN, 30L);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(p.getReviewedBy()).isEqualTo(ADMIN);
        assertThat(s.getStatus()).isEqualTo(StatementStatus.PAID);
        assertThat(s.getPaidAt()).isNotNull();
        assertThat(partner.getStatus()).isEqualTo(PartnerStatus.ACTIVE);
    }

    @Test
    void aPartnerWithOtherDebtStaysBlocked() {
        statementDue("390000");
        pendingPayment("390000");
        partner.setStatus(PartnerStatus.BLOCKED);
        when(statements.countOfPartner(eq(2L), any())).thenReturn(1L);

        service.approvePayment(ADMIN, 30L);

        assertThat(partner.getStatus()).isEqualTo(PartnerStatus.BLOCKED);
    }

    @Test
    void paymentApprovalIsRefusedForAWrongAmountAnOpenCycleOrAPaidStatement() {
        AdStatement s = statementDue("390000");
        AdPayment p = pendingPayment("100000");
        assertThatThrownBy(() -> service.approvePayment(ADMIN, 30L)).isInstanceOf(AdRuleException.class).hasMessageContaining("không khớp");
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);

        s.setStatus(StatementStatus.OPEN);
        assertThatThrownBy(() -> service.approvePayment(ADMIN, 30L)).isInstanceOf(AdRuleException.class).hasMessageContaining("chưa kết thúc");

        s.setStatus(StatementStatus.PAID);
        assertThatThrownBy(() -> service.approvePayment(ADMIN, 30L)).isInstanceOf(AdRuleException.class).hasMessageContaining("đã được thanh toán");
    }

    @Test
    void rejectingAPaymentKeepsTheStatementUnpaid() {
        AdStatement s = statementDue("390000");
        AdPayment p = pendingPayment("390000");

        service.rejectPayment(ADMIN, 30L, "Không thấy trong sao kê");

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(p.getRejectReason()).isEqualTo("Không thấy trong sao kê");
        assertThat(s.getStatus()).isEqualTo(StatementStatus.UNPAID);
        verify(notifications).notify(eq(PARTNER_USER), eq(NotificationType.AD_PAYMENT), anyString(), anyString(), any());
    }

    @Test
    void aReviewedPaymentCannotBeReviewedAgain() {
        pendingPayment("390000").setStatus(PaymentStatus.APPROVED);
        assertThatThrownBy(() -> service.rejectPayment(ADMIN, 30L, "x")).isInstanceOf(AdRuleException.class);
    }

    @Test
    void pauseAndResume() {
        banner.setStatus(BannerStatus.RUNNING);
        service.pauseBanner(ADMIN, 10L);
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.PAUSED);
        assertThatThrownBy(() -> service.pauseBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class);

        service.resumeBanner(ADMIN, 10L);
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.RUNNING);
        assertThatThrownBy(() -> service.resumeBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class);
    }

    @Test
    void resumeIsRefusedForABlockedPartnerOrAFullSide() {
        banner.setStatus(BannerStatus.PAUSED);
        when(banners.countByPlacementAndStatus(Placement.LEFT, BannerStatus.RUNNING)).thenReturn(5L);
        assertThatThrownBy(() -> service.resumeBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class).hasMessageContaining("đủ 5");
        partner.setStatus(PartnerStatus.BLOCKED);
        assertThatThrownBy(() -> service.resumeBanner(ADMIN, 10L)).isInstanceOf(AdRuleException.class).hasMessageContaining("quá hạn");
        assertThat(banner.getStatus()).isEqualTo(BannerStatus.PAUSED);
    }

    private AdReportQuery.MonthRow month(String key, String fixed, String cpc, String total) {
        AdReportQuery.MonthRow row = mock(AdReportQuery.MonthRow.class);
        when(row.getMonth()).thenReturn(key);
        when(row.getFixedFee()).thenReturn(new BigDecimal(fixed));
        when(row.getCpc()).thenReturn(new BigDecimal(cpc));
        when(row.getTotal()).thenReturn(new BigDecimal(total));
        return row;
    }

    private AdReportQuery.DebtRow debt(String total, String status) {
        AdReportQuery.DebtRow row = mock(AdReportQuery.DebtRow.class);
        when(row.getTotal()).thenReturn(new BigDecimal(total));
        when(row.getStatus()).thenReturn(status);
        return row;
    }

    private String stubReportThisAndLastMonth() {
        String thisMonth = YearMonth.now().toString();
        List<AdReportQuery.MonthRow> issued = List.of(month(thisMonth, "300000", "90000", "390000"));
        List<AdReportQuery.MonthRow> collected = List.of(month(thisMonth, "300000", "90000", "390000"));
        when(reports.issuedByMonth(any())).thenReturn(issued);
        when(reports.collectedByMonth(any())).thenReturn(collected);
        when(reports.runningEstimate()).thenReturn(new BigDecimal("324000"));
        return thisMonth;
    }

    @Test
    void revenueKeepsIssuedAndCollectedApartAndFillsEmptyMonths() {
        String thisMonth = stubReportThisAndLastMonth();
        List<AdReportQuery.DebtRow> debts = List.of(debt("100000", "UNPAID"), debt("50000", "OVERDUE"));
        when(reports.debts()).thenReturn(debts);

        AdViews.RevenueReport report = service.revenue(3);

        assertThat(report.rows()).hasSize(3);
        assertThat(report.rows().get(0).month()).isEqualTo(thisMonth);
        assertThat(report.rows().get(0).issuedCpc()).isEqualByComparingTo("90000");
        assertThat(report.rows().get(1).issuedTotal()).isEqualByComparingTo("0");
        assertThat(report.issuedTotal()).isEqualByComparingTo("390000");
        assertThat(report.collectedTotal()).isEqualByComparingTo("390000");
        assertThat(report.unpaid()).isEqualByComparingTo("100000");
        assertThat(report.overdue()).isEqualByComparingTo("50000");
        assertThat(report.runningEstimate()).isEqualByComparingTo("324000");
    }

    @Test
    void anUnknownPeriodFallsBackToSixMonths() {
        stubReportThisAndLastMonth();
        assertThat(service.revenue(999).months()).isEqualTo(6);
    }

    @Test
    void csvHasAHeaderAndOneLinePerMonth() {
        String thisMonth = stubReportThisAndLastMonth();
        String[] lines = service.revenueCsv(3).split("\r\n");
        assertThat(lines).hasSize(4);
        assertThat(lines[0]).startsWith("Tháng,");
        assertThat(lines[1]).isEqualTo(thisMonth + ",300000,90000,390000,300000,90000,390000");
    }
}
