package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdEligibility;
import com.vietmate.advertising.service.AdEligibility.State;
import com.vietmate.advertising.service.AdRules;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * BR-30 for all ACTIVE campaigns of a position: which ones may be shown now, and which wait because the five slots of their
 * province / city (nationwide counted apart) are taken by campaigns approved earlier.
 */
@Component
public class AdSelector {

    /** A campaign that may be shown now, with its partner and approved banners. */
    public record Candidate(AdCampaign campaign, Partner partner, List<AdBanner> banners) {
    }

    /** @param price price of one click today; null when the position has no price yet */
    public record Snapshot(BigDecimal price, List<Candidate> shown, Map<Long, State> states) {

        public State stateOf(Long campaignId) {
            return states.getOrDefault(campaignId, State.NOT_ACTIVE);
        }

        /** Candidates for a page of a province (its own campaigns and the nationwide ones). */
        public List<Candidate> forProvince(String province) {
            return shown.stream().filter(c -> c.campaign().getTargetProvince() == null
                    || Objects.equals(c.campaign().getTargetProvince(), province)).toList();
        }
    }

    private final AdCampaignRepository campaigns;
    private final AdBannerRepository banners;
    private final PartnerRepository partners;
    private final AdPriceRepository prices;

    public AdSelector(AdCampaignRepository campaigns, AdBannerRepository banners, PartnerRepository partners, AdPriceRepository prices) {
        this.campaigns = campaigns;
        this.banners = banners;
        this.partners = partners;
        this.prices = prices;
    }

    public BigDecimal priceOn(AdEnums.Placement placement, LocalDate day) {
        return prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(placement, day)
                .map(AdPrice::getCpcPrice).orElse(null);
    }

    public Snapshot snapshot(AdEnums.Placement placement, LocalDate today) {
        BigDecimal price = priceOn(placement, today);
        List<AdCampaign> active = campaigns.findByPlacementAndStatusOrderByActivatedAtAscIdAsc(placement, AdEnums.CampaignStatus.ACTIVE);
        if (active.isEmpty()) {
            return new Snapshot(price, List.of(), Map.of());
        }
        Map<Long, Partner> partnerById = partners.findAllById(active.stream().map(AdCampaign::getPartnerId).distinct().toList())
                .stream().collect(Collectors.toMap(Partner::getId, Function.identity()));
        Map<Long, List<AdBanner>> approved = banners.findByCampaignIdInAndStatus(active.stream().map(AdCampaign::getId).toList(),
                AdEnums.BannerStatus.APPROVED).stream().collect(Collectors.groupingBy(AdBanner::getCampaignId));
        Map<String, Integer> used = new HashMap<>();
        Map<Long, State> states = new HashMap<>();
        List<Candidate> shown = new ArrayList<>();
        for (AdCampaign c : active) {
            Partner p = partnerById.get(c.getPartnerId());
            List<AdBanner> own = approved.getOrDefault(c.getId(), List.of());
            State s = p == null ? State.NOT_ACTIVE : AdEligibility.check(p, c, price, !own.isEmpty(), today);
            if (s == State.RUNNING) {
                String group = c.getTargetProvince() == null ? "*" : c.getTargetProvince();
                int n = used.merge(group, 1, Integer::sum);
                if (n > AdRules.SLOTS) {
                    s = State.WAITING_SLOT;
                } else {
                    shown.add(new Candidate(c, p, own));
                }
            }
            states.put(c.getId(), s);
        }
        return new Snapshot(price, shown, states);
    }
}
