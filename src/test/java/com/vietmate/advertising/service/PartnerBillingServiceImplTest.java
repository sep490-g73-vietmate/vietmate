package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PaymentForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums.PaymentStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdEnums.StatementStatus;
import com.vietmate.advertising.entity.AdPayment;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPaymentRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.PartnerBillingServiceImpl;
import com.vietmate.advertising.service.impl.PartnerProfileServiceImpl;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** W11-4.4: UC141 View Billing Statements, UC142 Submit Payment, UC143 View Payment History (BF-05). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerBillingServiceImplTest {

    private static final Long USER = 5L;
    private static final Long NOT_PARTNER = 6L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 19);

    @Mock PartnerRepository partners;
    @Mock AdBannerRepository banners;
    @Mock AdStatementRepository statements;
    @Mock AdPaymentRepository payments;
    @Mock FileStorageService files;

    private PartnerBillingServiceImpl service;
    private AdStatement open;
    private AdStatement unpaid;
    private AdStatement paid;
    private AdStatement othersStatement;

    @BeforeEach
    void setUp() {
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        service = new PartnerBillingServiceImpl(partners, banners, statements, payments, files,
                Optional.of(Clock.fixed(TODAY.atTime(10, 0).atZone(zone).toInstant(), zone)));
        Partner partner = new Partner();
        partner.setId(1L);
        partner.setUserId(USER);
        when(partners.findByUserId(USER)).thenReturn(Optional.of(partner));
        when(partners.findByUserId(NOT_PARTNER)).thenReturn(Optional.empty());

        AdBanner banner = new AdBanner();
        banner.setId(7L);
        banner.setPartnerId(1L);
        banner.setTitle("Homestay Phố Núi");
        banner.setPlacement(Placement.LEFT);
        when(banners.findByPartnerIdOrderByIdDesc(1L)).thenReturn(List.of(banner));

        LocalDateTime c1 = LocalDateTime.of(2026, 9, 1, 9, 0);
        paid = statement(11L, 1, c1, StatementStatus.PAID);
        unpaid = statement(12L, 2, c1.plusDays(30), StatementStatus.UNPAID);
        open = AdStatement.open(7L, 3, c1.plusDays(60), BigDecimal.valueOf(300_000));
        open.setId(13L);
        othersStatement = AdStatement.open(99L, 1, c1, BigDecimal.valueOf(300_000));   // banner of another partner
        othersStatement.setId(20L);
        when(statements.findByBannerIdInOrderByCycleStartDescIdDesc(anyCollection())).thenReturn(List.of(open, unpaid, paid));
        when(statements.findById(12L)).thenReturn(Optional.of(unpaid));
        when(statements.findById(13L)).thenReturn(Optional.of(open));
        when(statements.findById(11L)).thenReturn(Optional.of(paid));
        when(statements.findById(20L)).thenReturn(Optional.of(othersStatement));
        when(payments.saveAndFlush(any())).thenAnswer(i -> { AdPayment p = i.getArgument(0); p.setId(50L); return p; });
        when(files.store(any(), eq("private/ad-receipts"), eq(FileRules.IMAGE_OR_PDF_5MB)))
                .thenReturn(new StoredFile("private/ad-receipts/r.jpg", "r.jpg", "image/jpeg", 3));
    }

    /** 45 valid clicks x 2.000 đ + 300.000 đ = 390.000 đ, closed 30 days after the start. */
    private static AdStatement statement(Long id, int cycle, LocalDateTime start, StatementStatus status) {
        AdStatement s = AdStatement.open(7L, cycle, start, BigDecimal.valueOf(300_000));
        s.setId(id);
        s.setValidClicks(45);
        s.close(start.plusDays(30), BigDecimal.valueOf(2_000), BigDecimal.valueOf(500_000));
        s.setStatus(status);
        return s;
    }

    private static PaymentForm form(long amount, String reference, LocalDate day) {
        PaymentForm f = new PaymentForm();
        f.setAmount(BigDecimal.valueOf(amount));
        f.setBankReference(reference);
        f.setTransferredOn(day);
        return f;
    }

    @Test
    @DisplayName("UC141: statements newest first with fee, clicks, CPC and total; only UNPAID / OVERDUE without a waiting payment can be paid")
    void statementsList() {
        List<PartnerBillingService.StatementRow> rows = service.statements(USER);

        assertThat(rows).extracting(PartnerBillingService.StatementRow::id).containsExactly(13L, 12L, 11L);
        PartnerBillingService.StatementRow two = rows.get(1);
        assertThat(two.bannerTitle()).isEqualTo("Homestay Phố Núi");
        assertThat(two.validClicks()).isEqualTo(45);
        assertThat(two.cpcAmount()).isEqualByComparingTo("90000");
        assertThat(two.totalAmount()).isEqualByComparingTo("390000");
        assertThat(rows).extracting(PartnerBillingService.StatementRow::payable).containsExactly(false, true, false);

        AdPayment waiting = new AdPayment();
        waiting.setStatementId(12L);
        waiting.setStatus(PaymentStatus.PENDING);
        when(payments.findByStatementIdInOrderByIdDesc(anyCollection())).thenReturn(List.of(waiting));
        PartnerBillingService.StatementRow again = service.statements(USER).get(1);
        assertThat(again.payable()).isFalse();
        assertThat(again.waiting()).isTrue();
    }

    @Test
    @DisplayName("UC141 – UC143: a user who is not a partner is refused")
    void notPartner() {
        assertThatThrownBy(() -> service.statements(NOT_PARTNER))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerProfileServiceImpl.NOT_PARTNER);
        assertThatThrownBy(() -> service.payments(NOT_PARTNER)).isInstanceOf(AdRuleException.class);
    }

    @Test
    @DisplayName("UC142: a payment for an UNPAID statement is saved PENDING with the bank code trimmed and the receipt stored privately")
    void submit() {
        MockMultipartFile receipt = new MockMultipartFile("receipt", "r.jpg", "image/jpeg", new byte[]{1, 2, 3});
        Long id = service.submitPayment(USER, 12L, form(390_000, "  VCB-0001 ", TODAY), receipt);

        assertThat(id).isEqualTo(50L);
        ArgumentCaptor<AdPayment> saved = ArgumentCaptor.forClass(AdPayment.class);
        verify(payments).saveAndFlush(saved.capture());
        AdPayment p = saved.getValue();
        assertThat(p.getStatementId()).isEqualTo(12L);
        assertThat(p.getAmount()).isEqualByComparingTo("390000");
        assertThat(p.getBankReference()).isEqualTo("VCB-0001");
        assertThat(p.getTransferredAt()).isEqualTo(TODAY.atStartOfDay());
        assertThat(p.getReceiptImagePath()).isEqualTo("private/ad-receipts/r.jpg");
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    @DisplayName("UC142: an OVERDUE statement can still be paid (BF-05 step 9); no receipt is fine")
    void overdue() {
        unpaid.setStatus(StatementStatus.OVERDUE);
        service.submitPayment(USER, 12L, form(390_000, "VCB-2", TODAY), null);
        verify(files, never()).store(any(), any(), any());
        verify(payments).saveAndFlush(any());
    }

    @Test
    @DisplayName("UC142: running (OPEN) or PAID statement refused; another partner's statement is not found")
    void notPayable() {
        assertThatThrownBy(() -> service.submitPayment(USER, 13L, form(1, "A", TODAY), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.NOT_PAYABLE);
        assertThatThrownBy(() -> service.submitPayment(USER, 11L, form(1, "A", TODAY), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.NOT_PAYABLE);
        assertThatThrownBy(() -> service.submitPayment(USER, 20L, form(1, "A", TODAY), null))
                .isInstanceOf(NotFoundException.class);
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("UC142 / NFR-REL-04: a payment still waiting, or a bank code used before, is refused; nothing saved")
    void duplicates() {
        when(payments.existsByStatementIdAndStatus(12L, PaymentStatus.PENDING)).thenReturn(true);
        assertThatThrownBy(() -> service.submitPayment(USER, 12L, form(390_000, "VCB-3", TODAY), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.WAITING);

        when(payments.existsByStatementIdAndStatus(12L, PaymentStatus.PENDING)).thenReturn(false);
        when(payments.existsByBankReferenceIgnoreCase("VCB-3")).thenReturn(true);
        assertThatThrownBy(() -> service.submitPayment(USER, 12L, form(390_000, "VCB-3", TODAY), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.REFERENCE_USED);
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("UC142: the same bank code sent twice at once hits the unique key: same message, the stored receipt is removed")
    void raceOnBankCode() {
        doThrow(new DataIntegrityViolationException("uk_ad_payments_bank_reference")).when(payments).saveAndFlush(any());
        MockMultipartFile receipt = new MockMultipartFile("receipt", "r.jpg", "image/jpeg", new byte[]{1});
        assertThatThrownBy(() -> service.submitPayment(USER, 12L, form(390_000, "VCB-4", TODAY), receipt))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.REFERENCE_USED);
        verify(files).delete("private/ad-receipts/r.jpg");
    }

    @Test
    @DisplayName("UC142: transfer date in the future or before the cycle started is refused")
    void dates() {
        assertThatThrownBy(() -> service.submitPayment(USER, 12L, form(390_000, "VCB-5", TODAY.plusDays(1)), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.FUTURE_DATE);
        assertThatThrownBy(() -> service.submitPayment(USER, 12L, form(390_000, "VCB-5", LocalDate.of(2026, 9, 1)), null))
                .isInstanceOf(AdRuleException.class).hasMessage(PartnerBillingServiceImpl.BEFORE_CYCLE);
    }

    @Test
    @DisplayName("UC143: payments newest first with the statement total and the Admin's reason")
    void history() {
        AdPayment rejected = new AdPayment();
        rejected.setId(60L);
        rejected.setStatementId(12L);
        rejected.setAmount(BigDecimal.valueOf(300_000));
        rejected.setBankReference("VCB-9");
        rejected.setTransferredAt(TODAY.atStartOfDay());
        rejected.setStatus(PaymentStatus.REJECTED);
        rejected.setRejectReason("Số tiền không khớp bảng kê");
        when(payments.findByStatementIdInOrderByIdDesc(anyCollection())).thenReturn(List.of(rejected));

        List<PartnerBillingService.PaymentRow> rows = service.payments(USER);

        assertThat(rows).hasSize(1);
        PartnerBillingService.PaymentRow r = rows.get(0);
        assertThat(r.cycleNo()).isEqualTo(2);
        assertThat(r.statementTotal()).isEqualByComparingTo("390000");
        assertThat(r.status()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(r.rejectReason()).isEqualTo("Số tiền không khớp bảng kê");
        assertThat(r.hasReceipt()).isFalse();
    }

    @Test
    @DisplayName("receipt: only the partner's own payment with a file")
    void receipt() {
        AdPayment other = new AdPayment();
        other.setId(70L);
        other.setStatementId(20L);
        other.setReceiptImagePath("private/ad-receipts/x.jpg");
        when(payments.findById(70L)).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.receipt(USER, 70L)).isInstanceOf(NotFoundException.class);
        verify(files, never()).load(any());
    }
}
