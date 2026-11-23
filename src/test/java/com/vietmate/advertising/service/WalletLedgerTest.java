package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdEnums.TransactionType;
import com.vietmate.advertising.entity.AdWalletTransaction;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdWalletTransactionRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.WalletLedger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** BR-27: the balance changes only with a new ledger row and never goes below 0. */
@ExtendWith(MockitoExtension.class)
class WalletLedgerTest {

    @Mock PartnerRepository partners;
    @Mock AdWalletTransactionRepository transactions;

    @Test
    void postAddsARowWithTheNewBalance() {
        when(transactions.save(any())).thenAnswer(i -> i.getArgument(0));
        Partner p = partner(1, 3, 10_000);
        AdWalletTransaction t = new WalletLedger(partners, transactions)
                .post(p, TransactionType.CLICK_CHARGE, BigDecimal.valueOf(-1500), NOW, x -> x.click(9L));
        assertThat(p.getWalletBalance()).isEqualByComparingTo("8500");
        assertThat(t.getBalanceAfter()).isEqualByComparingTo("8500");
        assertThat(t.getClickId()).isEqualTo(9L);
        verify(partners).save(p);
    }

    @Test
    void neverNegativeAndNeverZero() {
        WalletLedger ledger = new WalletLedger(partners, transactions);
        Partner p = partner(1, 3, 1000);
        assertThatThrownBy(() -> ledger.post(p, TransactionType.ADJUSTMENT, BigDecimal.valueOf(-1001), NOW, x -> x))
                .isInstanceOf(AdRuleException.class).hasMessageContaining("BR-27");
        assertThatThrownBy(() -> ledger.post(p, TransactionType.ADJUSTMENT, BigDecimal.ZERO, NOW, x -> x))
                .isInstanceOf(AdRuleException.class);
        assertThat(p.getWalletBalance()).isEqualByComparingTo("1000");
        verifyNoInteractions(transactions);
    }
}
