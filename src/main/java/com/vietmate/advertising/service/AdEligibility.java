package com.vietmate.advertising.service;

import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.Partner;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Display conditions of BR-30. "Wallet empty", "daily budget reached" and "not started" are not statuses: the campaign stays
 * ACTIVE and is shown again by itself (top-up, new day, start date).
 */
public final class AdEligibility {

    private AdEligibility() {
    }

    /** Why a campaign is or is not shown now; the label is what the partner sees on SCR-48 (UC137). */
    public enum State {
        RUNNING("Đang chạy"),
        WAITING_SLOT("Chờ đến lượt – đã đủ 5 chiến dịch ở vị trí này"),
        NOT_STARTED("Chờ đến ngày bắt đầu"),
        NO_MONEY("Tạm ẩn – ví hết tiền"),
        DAILY_LIMIT("Tạm ẩn – đã đủ ngân sách hôm nay"),
        TOTAL_LIMIT("Tạm ẩn – đã hết ngân sách tổng"),
        NO_BANNER("Chưa có banner được duyệt"),
        NO_PRICE("Vị trí chưa có giá"),
        PARTNER_LOCKED("Tạm ngưng – tài khoản đối tác bị khóa"),
        NOT_ACTIVE("Không hiển thị");

        private final String label;

        State(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * BR-30 for one campaign, except the slot limit which needs the other campaigns.
     *
     * @param price price of one click of the position today; null when the position has no price
     */
    public static State check(Partner partner, AdCampaign c, BigDecimal price, boolean hasApprovedBanner, LocalDate today) {
        if (!partner.isActive()) {
            return State.PARTNER_LOCKED;
        }
        if (c.getStatus() != CampaignStatus.ACTIVE) {
            return State.NOT_ACTIVE;
        }
        if (!hasApprovedBanner) {
            return State.NO_BANNER;
        }
        if (today.isBefore(c.getStartDate())) {
            return State.NOT_STARTED;
        }
        if (!c.runsOn(today)) {
            return State.NOT_ACTIVE;
        }
        if (price == null) {
            return State.NO_PRICE;
        }
        if (partner.getWalletBalance().compareTo(price) < 0) {
            return State.NO_MONEY;
        }
        if (c.getTotalBudget() != null && c.getSpentTotal().add(price).compareTo(c.getTotalBudget()) > 0) {
            return State.TOTAL_LIMIT;
        }
        if (c.spentOn(today).add(price).compareTo(c.getDailyBudget()) > 0) {
            return State.DAILY_LIMIT;
        }
        return State.RUNNING;
    }
}
