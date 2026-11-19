package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdImpressionRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.AdJobServiceImpl;
import com.vietmate.advertising.service.impl.AdSelector;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** JOB-08 – JOB-10 and the impression clean-up of JOB-05. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdJobServiceImplTest {

    @Mock AdCampaignRepository campaigns;
    @Mock PartnerRepository partners;
    @Mock AdImpressionRepository impressions;
    @Mock AdSelector selector;
    @Mock NotificationService notifications;

    private AdJobServiceImpl service;
    private Partner partner;

    @BeforeEach
    void setUp() {
        service = new AdJobServiceImpl(campaigns, partners, impressions, selector, notifications, clock());
        partner = partner(1, 3, 30_000);
        when(selector.priceOn(any(), any())).thenReturn(PRICE);
        when(partners.findById(1L)).thenReturn(Optional.of(partner));
    }

    @Test
    void endsCampaignsPastTheirEndDateOrTotalBudget() {
        AdCampaign past = campaign(1, 1, CampaignStatus.ACTIVE);
        past.setEndDate(TODAY.minusDays(1));
        AdCampaign spent = campaign(2, 1, CampaignStatus.PAUSED);
        spent.setTotalBudget(BigDecimal.valueOf(30_000));
        spent.setSpentTotal(BigDecimal.valueOf(29_000));
        AdCampaign running = campaign(3, 1, CampaignStatus.ACTIVE);
        when(campaigns.findByStatusInOrderByIdDesc(any())).thenReturn(List.of(past, spent, running));
        assertThat(service.endCampaigns()).isEqualTo(2);
        assertThat(past.getStatus()).isEqualTo(CampaignStatus.ENDED);
        assertThat(spent.getStatus()).isEqualTo(CampaignStatus.ENDED);
        assertThat(running.getStatus()).isEqualTo(CampaignStatus.ACTIVE);
        verify(notifications, times(2)).notify(eq(3L), any(), anyString(), anyString(), anyString());
    }

    @Test
    void lowBalanceAlertOnceADay() {
        when(partners.findByStatus(any())).thenReturn(List.of(partner));
        when(campaigns.findByPartnerIdAndStatusIn(eq(1L), any())).thenReturn(List.of(campaign(1, 1, CampaignStatus.ACTIVE)));
        assertThat(service.sendAlerts()).isEqualTo(1);
        verify(notifications).notify(eq(3L), any(), anyString(), eq(AdRules.msg110(20)), eq("/wallet"));
        assertThat(partner.getLowBalanceAlertedOn()).isEqualTo(TODAY);
        assertThat(service.sendAlerts()).isZero();
    }

    @Test
    void emptyWalletGetsMsg111() {
        partner.setWalletBalance(BigDecimal.valueOf(1000));
        when(partners.findByStatus(any())).thenReturn(List.of(partner));
        when(campaigns.findByPartnerIdAndStatusIn(eq(1L), any())).thenReturn(List.of(campaign(1, 1, CampaignStatus.ACTIVE)));
        service.sendAlerts();
        verify(notifications).notify(eq(3L), any(), anyString(), eq(AdRules.MSG111), eq("/wallet"));
    }

    @Test
    void resetAndCleanUp() {
        when(campaigns.resetDailySpend(TODAY)).thenReturn(4);
        when(impressions.deleteOlderThan(NOW.minusDays(90))).thenReturn(7);
        assertThat(service.resetDailyBudgets()).isEqualTo(4);
        assertThat(service.cleanUpImpressions()).isEqualTo(7);
    }
}
