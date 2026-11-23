package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.impl.AdSelector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.vietmate.advertising.service.AdTestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** BR-30: at most five campaigns per position and province / city are shown, earliest approved first. */
@ExtendWith(MockitoExtension.class)
class AdSelectorTest {

    @Mock AdCampaignRepository campaigns;
    @Mock AdBannerRepository banners;
    @Mock PartnerRepository partners;
    @Mock AdPriceRepository prices;

    @Test
    void sixthCampaignOfAProvinceWaitsWhileNationwideCountsApart() {
        List<AdCampaign> list = new ArrayList<>();
        for (long i = 1; i <= 6; i++) {
            list.add(campaign(i, 1, CampaignStatus.ACTIVE));
        }
        AdCampaign nationwide = campaign(7, 1, CampaignStatus.ACTIVE);
        nationwide.setTargetProvince(null);
        list.add(nationwide);
        when(prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(any(), any()))
                .thenReturn(Optional.of(new AdPrice(AdEnums.Placement.PROVINCE, PRICE, TODAY.minusMonths(1), null)));
        when(campaigns.findByPlacementAndStatusOrderByActivatedAtAscIdAsc(AdEnums.Placement.PROVINCE, CampaignStatus.ACTIVE)).thenReturn(list);
        when(partners.findAllById(any())).thenReturn(List.of(partner(1, 3, 1_000_000)));
        when(banners.findByCampaignIdInAndStatus(any(), any())).thenReturn(
                list.stream().map(c -> banner(c.getId() * 10, c.getId(), BannerStatus.APPROVED)).toList());

        AdSelector.Snapshot s = new AdSelector(campaigns, banners, partners, prices).snapshot(AdEnums.Placement.PROVINCE, TODAY);

        assertThat(s.shown()).hasSize(6);
        assertThat(s.stateOf(6L)).isEqualTo(AdEligibility.State.WAITING_SLOT);
        assertThat(s.stateOf(7L)).isEqualTo(AdEligibility.State.RUNNING);
        assertThat(s.forProvince("Hà Giang")).extracting(c -> c.campaign().getId()).containsExactly(7L);
        assertThat(s.forProvince("Lâm Đồng")).hasSize(6);
    }
}
