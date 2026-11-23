package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.TransferForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdTopUpRepository;
import com.vietmate.advertising.repository.AdWalletTransactionRepository;
import com.vietmate.advertising.service.impl.WalletServiceImpl;
import com.vietmate.common.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** UC141 – UC143 (BR-28, MSG106, MSG107, MSG109). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WalletServiceImplTest {

    private static final Long USER = 3L;

    @Mock PartnerService partnerService;
    @Mock AdTopUpRepository topUps;
    @Mock AdWalletTransactionRepository transactions;
    @Mock AdPriceRepository prices;
    @Mock FileStorageService files;

    private WalletServiceImpl service;
    private Partner partner;

    @BeforeEach
    void setUp() {
        service = new WalletServiceImpl(partnerService, topUps, transactions, prices, files, clock(), "Bank", "1", "VM");
        partner = partner(1, USER, 0);
        when(partnerService.require(USER)).thenReturn(partner);
        when(topUps.save(any())).thenAnswer(i -> { AdTopUp t = i.getArgument(0); t.setId(123L); return t; });
    }

    @Test
    void topUpGetsItsTransferCode() {
        AdTopUp t = service.createTopUp(USER, BigDecimal.valueOf(500_000));
        assertThat(t.getTransferCode()).isEqualTo("VM NAP 000123");
        assertThat(t.getStatus()).isEqualTo(AdEnums.TopUpStatus.PENDING);
    }

    @Test
    void minimumAndLockedPartner() {
        assertThatThrownBy(() -> service.createTopUp(USER, BigDecimal.valueOf(199_999))).hasMessage(AdRules.MSG106);
        partner.setStatus(AdEnums.PartnerStatus.LOCKED);
        assertThatThrownBy(() -> service.createTopUp(USER, BigDecimal.valueOf(500_000))).hasMessage(AdRules.MSG109);
    }

    @Test
    void aPartnerWaitingForTheDocumentCheckCannotTopUp() {
        partner.setVerificationStatus(AdEnums.PartnerVerification.PENDING);
        assertThatThrownBy(() -> service.createTopUp(USER, BigDecimal.valueOf(500_000))).hasMessage(AdRules.MSG116);
        partner.setVerificationStatus(AdEnums.PartnerVerification.REJECTED);
        assertThatThrownBy(() -> service.createTopUp(USER, BigDecimal.valueOf(500_000))).hasMessage(AdRules.MSG116);
        verify(topUps, never()).save(any());
    }

    private AdTopUp pending() {
        AdTopUp t = new AdTopUp();
        t.setId(6L);
        t.setPartnerId(1L);
        t.setAmount(BigDecimal.valueOf(300_000));
        t.setCreatedAt(NOW.minusHours(1));
        when(topUps.findById(6L)).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void reportTransferRefusesAnApprovedBankCode() {
        AdTopUp t = pending();
        TransferForm f = new TransferForm();
        f.setBankReference("vcb-1");
        f.setTransferredAt(NOW.minusMinutes(10));
        when(topUps.existsByApprovedReference("VCB-1")).thenReturn(true);
        assertThatThrownBy(() -> service.reportTransfer(USER, 6L, f, null)).hasMessage(AdRules.MSG107);
        when(topUps.existsByApprovedReference("VCB-1")).thenReturn(false);
        service.reportTransfer(USER, 6L, f, null);
        assertThat(t.getBankReference()).isEqualTo("VCB-1");
        assertThat(t.isReported()).isTrue();
    }

    @Test
    void cancelOnlyWhilePending() {
        AdTopUp t = pending();
        service.cancelTopUp(USER, 6L);
        assertThat(t.getStatus()).isEqualTo(AdEnums.TopUpStatus.CANCELLED);
        assertThatThrownBy(() -> service.cancelTopUp(USER, 6L)).isInstanceOf(AdRuleException.class);
    }
}
