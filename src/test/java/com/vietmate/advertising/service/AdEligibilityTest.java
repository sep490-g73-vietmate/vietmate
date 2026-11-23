package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdEnums.PartnerStatus;
import com.vietmate.advertising.entity.Partner;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;

/** BR-30 display conditions. */
class AdEligibilityTest {

    private final Partner partner = partner(1, 3, 100_000);
    private final AdCampaign c = campaign(1, 1, CampaignStatus.ACTIVE);

    private AdEligibility.State check() {
        return AdEligibility.check(partner, c, PRICE, true, TODAY);
    }

    @Test
    void runningWhenEverythingHolds() {
        assertThat(check()).isEqualTo(AdEligibility.State.RUNNING);
    }

    @Test
    void walletBelowOneClickHides() {
        partner.setWalletBalance(BigDecimal.valueOf(1499));
        assertThat(check()).isEqualTo(AdEligibility.State.NO_MONEY);
    }

    @Test
    void dailyBudgetReachedHidesOnlyToday() {
        c.addSpend(BigDecimal.valueOf(29_000), TODAY);
        assertThat(check()).isEqualTo(AdEligibility.State.DAILY_LIMIT);
        assertThat(AdEligibility.check(partner, c, PRICE, true, TODAY.plusDays(1))).isEqualTo(AdEligibility.State.RUNNING);
    }

    @Test
    void totalBudgetAndStartDateAndLockAndBanner() {
        c.setTotalBudget(BigDecimal.valueOf(30_000));
        c.setSpentTotal(BigDecimal.valueOf(29_000));
        assertThat(check()).isEqualTo(AdEligibility.State.TOTAL_LIMIT);
        c.setTotalBudget(null);
        c.setStartDate(TODAY.plusDays(2));
        assertThat(check()).isEqualTo(AdEligibility.State.NOT_STARTED);
        c.setStartDate(TODAY);
        assertThat(AdEligibility.check(partner, c, PRICE, false, TODAY)).isEqualTo(AdEligibility.State.NO_BANNER);
        partner.setStatus(PartnerStatus.LOCKED);
        assertThat(check()).isEqualTo(AdEligibility.State.PARTNER_LOCKED);
    }
}
