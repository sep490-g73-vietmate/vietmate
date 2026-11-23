package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdImpressionRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdClock;
import com.vietmate.advertising.service.AdJobService;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

@Service
public class AdJobServiceImpl implements AdJobService {

    static final int ENDING_SOON_DAYS = 2;
    static final int IMPRESSION_DAYS = 90;

    private final AdCampaignRepository campaigns;
    private final PartnerRepository partners;
    private final AdImpressionRepository impressions;
    private final AdSelector selector;
    private final NotificationService notifications;
    private final AdClock clock;

    public AdJobServiceImpl(AdCampaignRepository campaigns, PartnerRepository partners, AdImpressionRepository impressions,
                            AdSelector selector, NotificationService notifications, AdClock clock) {
        this.campaigns = campaigns;
        this.partners = partners;
        this.impressions = impressions;
        this.selector = selector;
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    @Transactional
    public int resetDailyBudgets() {
        return campaigns.resetDailySpend(clock.today());
    }

    @Override
    @Transactional
    public int endCampaigns() {
        LocalDate today = clock.today();
        LocalDateTime now = clock.now();
        int ended = 0;
        for (AdCampaign c : campaigns.findByStatusInOrderByIdDesc(List.of(CampaignStatus.ACTIVE, CampaignStatus.PAUSED))) {
            BigDecimal price = selector.priceOn(c.getPlacement(), today);
            boolean pastEnd = c.getEndDate() != null && c.getEndDate().isBefore(today);
            boolean spent = c.getTotalBudget() != null && price != null && c.getSpentTotal().add(price).compareTo(c.getTotalBudget()) > 0;
            if (!pastEnd && !spent) {
                continue;
            }
            c.setStatus(CampaignStatus.ENDED);
            c.setEndedAt(now);
            ended++;
            partners.findById(c.getPartnerId()).ifPresent(p -> notifications.notify(p.getUserId(), NotificationType.BANNER,
                    "Chiến dịch đã kết thúc", "Chiến dịch \"" + c.getName() + "\" đã kết thúc vì "
                            + (pastEnd ? "đã qua ngày kết thúc." : "đã dùng hết ngân sách tổng.")
                            + " Bạn có thể gia hạn ngày hoặc tăng ngân sách để chạy tiếp.", "/campaigns/" + c.getId()));
        }
        return ended;
    }

    @Override
    @Transactional
    public int sendAlerts() {
        LocalDate today = clock.today();
        BigDecimal cheapest = Stream.of(AdEnums.Placement.values()).map(p -> selector.priceOn(p, today))
                .filter(Objects::nonNull).min(BigDecimal::compareTo).orElse(null);
        int sent = 0;
        if (cheapest != null) {
            for (Partner p : partners.findByStatus(AdEnums.PartnerStatus.ACTIVE)) {
                if (today.equals(p.getLowBalanceAlertedOn())
                        || campaigns.findByPartnerIdAndStatusIn(p.getId(), List.of(CampaignStatus.ACTIVE)).isEmpty()) {
                    continue;
                }
                long clicksLeft = p.getWalletBalance().divide(cheapest, 0, RoundingMode.DOWN).longValue();
                String text;
                if (clicksLeft == 0) {
                    text = AdRules.MSG111;
                } else if (clicksLeft < AdRules.LOW_BALANCE_CLICKS) {
                    text = AdRules.msg110(clicksLeft);
                } else {
                    continue;
                }
                notifications.notify(p.getUserId(), NotificationType.AD_PAYMENT, clicksLeft == 0 ? "Ví quảng cáo đã hết tiền"
                        : "Ví quảng cáo sắp hết tiền", text, "/wallet");
                p.setLowBalanceAlertedOn(today);
                sent++;
            }
        }
        for (AdCampaign c : campaigns.findByStatusAndEndDate(CampaignStatus.ACTIVE, today.plusDays(ENDING_SOON_DAYS))) {
            partners.findById(c.getPartnerId()).ifPresent(p -> notifications.notify(p.getUserId(), NotificationType.BANNER,
                    "Chiến dịch sắp kết thúc", "Chiến dịch \"" + c.getName() + "\" sẽ kết thúc sau " + ENDING_SOON_DAYS + " ngày.",
                    "/campaigns/" + c.getId()));
            sent++;
        }
        return sent;
    }

    @Override
    @Transactional
    public int cleanUpImpressions() {
        return impressions.deleteOlderThan(clock.now().minusDays(IMPRESSION_DAYS));
    }
}
