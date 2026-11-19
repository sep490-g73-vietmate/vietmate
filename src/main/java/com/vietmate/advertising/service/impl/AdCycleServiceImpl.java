package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdCycleService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AdCycleServiceImpl implements AdCycleService {

    private final AdStatementRepository statements;
    private final AdBannerRepository banners;
    private final PartnerRepository partners;
    private final NotificationService notifications;

    public AdCycleServiceImpl(AdStatementRepository statements, AdBannerRepository banners,
                              PartnerRepository partners, NotificationService notifications) {
        this.statements = statements;
        this.banners = banners;
        this.partners = partners;
        this.notifications = notifications;
    }

    @Override
    @Transactional
    public int closeEndedCycles() {
        List<AdStatement> ended = statements.findByStatusAndCycleEndLessThanEqual(AdEnums.StatementStatus.OPEN, LocalDateTime.now());
        for (AdStatement s : ended) {
            AdBanner banner = banners.findById(s.getBannerId()).orElseThrow();
            s.close(s.getCycleEnd(), banner.getCpcPrice(), banner.getCpcCapPerCycle());
            if (banner.getStatus() == AdEnums.BannerStatus.RUNNING || banner.getStatus() == AdEnums.BannerStatus.PAUSED) {
                statements.save(AdStatement.open(banner.getId(), s.getCycleNo() + 1, s.getCycleEnd(), banner.getFixedFee()));
            }
            Partner partner = partners.findById(banner.getPartnerId()).orElseThrow();
            notifications.notify(partner.getUserId(), NotificationType.AD_STATEMENT, "Bảng kê quảng cáo mới",
                    "Banner \"" + banner.getTitle() + "\" có bảng kê kỳ " + s.getCycleNo() + ". Vui lòng thanh toán trước hạn.", "/partner/statements");
        }
        return ended.size();
    }

    @Override
    @Transactional
    public int markOverdue() {
        LocalDateTime now = LocalDateTime.now();
        List<AdStatement> late = statements.findByStatusAndDueAtBefore(AdEnums.StatementStatus.UNPAID, now);
        Set<Long> blocked = new HashSet<>();
        for (AdStatement s : late) {
            s.setStatus(AdEnums.StatementStatus.OVERDUE);
            Long partnerId = banners.findById(s.getBannerId()).orElseThrow().getPartnerId();
            if (blocked.add(partnerId)) {
                block(partnerId, now);
            }
        }
        return late.size();
    }

    private void block(Long partnerId, LocalDateTime now) {
        for (AdBanner banner : banners.findByPartnerIdAndStatus(partnerId, AdEnums.BannerStatus.RUNNING)) {
            banner.setStatus(AdEnums.BannerStatus.ENDED);
            banner.setEndedAt(now);
            statements.findFirstByBannerIdAndStatus(banner.getId(), AdEnums.StatementStatus.OPEN)
                    .ifPresent(open -> open.close(now, banner.getCpcPrice(), banner.getCpcCapPerCycle()));
        }
        Partner partner = partners.findById(partnerId).orElseThrow();
        partner.setStatus(AdEnums.PartnerStatus.BLOCKED);
        notifications.notify(partner.getUserId(), NotificationType.AD_STATEMENT, "Bảng kê quá hạn",
                "Bạn có bảng kê quá hạn: các banner đang chạy đã dừng và bạn chưa gửi được banner mới cho đến khi trả hết.", "/partner/statements");
    }
}
