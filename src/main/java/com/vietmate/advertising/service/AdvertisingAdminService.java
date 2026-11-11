package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.repository.AdReportQuery;
import org.springframework.core.io.Resource;

import java.util.List;

/** What the Admin does with advertising (UC144 – UC150). Only Admins may call it. */
public interface AdvertisingAdminService {

    AdViews.Todo todo();

    List<AdPrice> prices();

    /** Current prices, one row per side (UC135, UC144). */
    List<AdPrice> currentPrices();

    /** UC144: a new row from a date on; old rows stay and running banners keep their approval price. */
    void addPrice(Long adminId, AdPriceForm form);

    List<AdReportQuery.ReviewRow> bannersToReview();

    /** UC145: a new banner starts running and cycle 1 opens; an edit of a running banner replaces the old content. */
    void approveBanner(Long adminId, Long bannerId);

    /** UC146: a new banner becomes REJECTED; an edit is dropped and the old content keeps running. */
    void rejectBanner(Long adminId, Long bannerId, String reason);

    List<AdReportQuery.PaymentRow> paymentsToReview();

    /** UC147: the statement becomes PAID; a blocked partner with no other debt is unblocked. */
    void approvePayment(Long adminId, Long paymentId);

    /** UC148: the partner must pay again. */
    void rejectPayment(Long adminId, Long paymentId, String reason);

    List<AdReportQuery.RunningRow> runningBanners();

    /** UC149: the fixed fee of the cycle is still charged while paused. */
    void pauseBanner(Long adminId, Long bannerId);

    void resumeBanner(Long adminId, Long bannerId);

    /** UC150, for the last 3, 6 or 12 months. */
    AdViews.RevenueReport revenue(int months);

    /** The monthly table of {@link #revenue(int)} as CSV for Excel. */
    String revenueCsv(int months);

    Resource bannerImage(Long bannerId, boolean pendingVersion);

    Resource paymentReceipt(Long paymentId);
}
