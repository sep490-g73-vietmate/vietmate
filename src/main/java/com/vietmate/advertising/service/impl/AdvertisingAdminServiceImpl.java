package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPayment;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.AdStatement;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdReportQuery;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPaymentRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdvertisingAdminService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@PreAuthorize("hasRole('ADMIN')")
public class AdvertisingAdminServiceImpl implements AdvertisingAdminService {

    /** Rule 21 of database/vietmate.sql: at most 5 RUNNING banners per side of the home page. */
    static final int MAX_RUNNING_PER_SIDE = 5;
    private static final int REASON_MAX = 500;
    private static final Set<Integer> REPORT_MONTHS = Set.of(3, 6, 12);
    private static final int DEFAULT_MONTHS = 6;

    private final PartnerRepository partners;
    private final AdPriceRepository prices;
    private final AdBannerRepository banners;
    private final AdStatementRepository statements;
    private final AdPaymentRepository payments;
    private final AdReportQuery reports;
    private final NotificationService notifications;
    private final FileStorageService files;

    public AdvertisingAdminServiceImpl(PartnerRepository partners, AdPriceRepository prices,
                                       AdBannerRepository banners, AdStatementRepository statements,
                                       AdPaymentRepository payments, AdReportQuery reports,
                                       NotificationService notifications, FileStorageService files) {
        this.partners = partners;
        this.prices = prices;
        this.banners = banners;
        this.statements = statements;
        this.payments = payments;
        this.reports = reports;
        this.notifications = notifications;
        this.files = files;
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.Todo todo() {
        return new AdViews.Todo(reports.countBannersToReview(), reports.countPaymentsToReview(), reports.countOverdue());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> prices() {
        return prices.findAllByOrderByEffectiveFromDescPlacementAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> currentPrices() {
        List<AdPrice> current = new ArrayList<>();
        for (AdEnums.Placement placement : AdEnums.Placement.values()) {
            priceOn(placement, LocalDate.now()).ifPresent(current::add);
        }
        return current;
    }

    private java.util.Optional<AdPrice> priceOn(AdEnums.Placement placement, LocalDate date) {
        return prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(placement, date);
    }

    @Override
    @Transactional
    public void addPrice(Long adminId, AdPriceForm form) {
        if (form.getEffectiveFrom().isBefore(LocalDate.now())) {
            throw new AdRuleException("Ngày hiệu lực phải từ hôm nay trở đi để không làm thay đổi giá đã áp dụng.");
        }
        if (prices.existsByPlacementAndEffectiveFrom(form.getPlacement(), form.getEffectiveFrom())) {
            throw new AdRuleException("Vị trí này đã có giá cho ngày hiệu lực đã chọn.");
        }
        prices.save(new AdPrice(form.getPlacement(), form.getFixedFee(), form.getCpcPrice(), form.getEffectiveFrom(), adminId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdReportQuery.ReviewRow> bannersToReview() {
        return reports.bannersToReview();
    }

    @Override
    @Transactional
    public void approveBanner(Long adminId, Long bannerId) {
        AdBanner banner = banner(bannerId);
        Partner partner = partner(banner);
        LocalDateTime now = LocalDateTime.now();
        if (banner.getStatus() == AdEnums.BannerStatus.PENDING) {
            if (partner.getStatus() == AdEnums.PartnerStatus.BLOCKED) {
                throw new AdRuleException("Đối tác đang có bảng kê quá hạn nên chưa duyệt được banner mới.");
            }
            requireFreeSlot(banner);
            AdPrice price = priceOn(banner.getPlacement(), now.toLocalDate())
                    .orElseThrow(() -> new AdRuleException("Vị trí này chưa có bảng giá có hiệu lực."));
            banner.setFixedFee(price.getFixedFeePerCycle());
            banner.setCpcPrice(price.getCpcPrice());
            banner.setStatus(AdEnums.BannerStatus.RUNNING);
            banner.setApprovedAt(now);
            statements.save(AdStatement.open(banner.getId(), 1, now, price.getFixedFeePerCycle()));
        } else if (isPendingEdit(banner)) {
            banner.setTitle(banner.getPendingTitle());
            banner.setTargetUrl(banner.getPendingTargetUrl());
            if (banner.getPendingImagePath() != null) {
                banner.setImagePath(banner.getPendingImagePath());
            }
            clearEdit(banner);
        } else {
            throw new AdRuleException("Banner này không còn chờ duyệt.");
        }
        banner.setReviewedBy(adminId);
        banner.setReviewedAt(now);
        banner.setRejectReason(null);
        notifications.notify(partner.getUserId(), NotificationType.BANNER, "Banner đã được duyệt",
                "Banner \"" + banner.getTitle() + "\" đã được duyệt.", null);
    }

    @Override
    @Transactional
    public void rejectBanner(Long adminId, Long bannerId, String reason) {
        String why = reason(reason);
        AdBanner banner = banner(bannerId);
        if (banner.getStatus() == AdEnums.BannerStatus.PENDING) {
            banner.setStatus(AdEnums.BannerStatus.REJECTED);
        } else if (isPendingEdit(banner)) {
            clearEdit(banner);
        } else {
            throw new AdRuleException("Banner này không còn chờ duyệt.");
        }
        banner.setRejectReason(why);
        banner.setReviewedBy(adminId);
        banner.setReviewedAt(LocalDateTime.now());
        notifications.notify(partner(banner).getUserId(), NotificationType.BANNER, "Banner bị từ chối",
                "Banner \"" + banner.getTitle() + "\" bị từ chối. Lý do: " + why, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdReportQuery.PaymentRow> paymentsToReview() {
        return reports.paymentsToReview();
    }

    @Override
    @Transactional
    public void approvePayment(Long adminId, Long paymentId) {
        AdPayment payment = pendingPayment(paymentId);
        AdStatement statement = statements.findById(payment.getStatementId())
                .orElseThrow(() -> new NotFoundException("Statement " + payment.getStatementId()));
        if (statement.getStatus() == AdEnums.StatementStatus.PAID) {
            throw new AdRuleException("Bảng kê này đã được thanh toán.");
        }
        if (statement.getStatus() == AdEnums.StatementStatus.OPEN) {
            throw new AdRuleException("Kỳ của bảng kê này chưa kết thúc.");
        }
        if (payment.getAmount().compareTo(statement.getTotalAmount()) != 0) {
            throw new AdRuleException("Số tiền không khớp tổng bảng kê, vui lòng từ chối khoản này.");
        }
        LocalDateTime now = LocalDateTime.now();
        review(payment, adminId, now, AdEnums.PaymentStatus.APPROVED, null);
        statement.setStatus(AdEnums.StatementStatus.PAID);
        statement.setPaidAt(now);

        AdBanner banner = banners.findById(statement.getBannerId())
                .orElseThrow(() -> new NotFoundException("Banner " + statement.getBannerId()));
        Partner partner = partner(banner);
        if (partner.getStatus() == AdEnums.PartnerStatus.BLOCKED
                && statements.countOfPartner(partner.getId(), List.of(AdEnums.StatementStatus.UNPAID, AdEnums.StatementStatus.OVERDUE)) == 0) {
            partner.setStatus(AdEnums.PartnerStatus.ACTIVE);
        }
        notifications.notify(partner.getUserId(), NotificationType.AD_PAYMENT, "Thanh toán đã được duyệt",
                "Khoản thanh toán cho bảng kê kỳ " + statement.getCycleNo() + " của banner \"" + banner.getTitle() + "\" đã được duyệt.", "/partner/statements");
    }

    @Override
    @Transactional
    public void rejectPayment(Long adminId, Long paymentId, String reason) {
        String why = reason(reason);
        AdPayment payment = pendingPayment(paymentId);
        review(payment, adminId, LocalDateTime.now(), AdEnums.PaymentStatus.REJECTED, why);
        AdStatement statement = statements.findById(payment.getStatementId())
                .orElseThrow(() -> new NotFoundException("Statement " + payment.getStatementId()));
        AdBanner banner = banners.findById(statement.getBannerId())
                .orElseThrow(() -> new NotFoundException("Banner " + statement.getBannerId()));
        notifications.notify(partner(banner).getUserId(), NotificationType.AD_PAYMENT, "Thanh toán bị từ chối",
                "Khoản thanh toán cho bảng kê kỳ " + statement.getCycleNo() + " bị từ chối. Lý do: " + why, "/partner/statements");
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdReportQuery.RunningRow> runningBanners() {
        return reports.runningBanners();
    }

    @Override
    @Transactional
    public void pauseBanner(Long adminId, Long bannerId) {
        AdBanner banner = banner(bannerId);
        if (banner.getStatus() != AdEnums.BannerStatus.RUNNING) {
            throw new AdRuleException("Chỉ tạm dừng được banner đang chạy.");
        }
        banner.setStatus(AdEnums.BannerStatus.PAUSED);
        notifications.notify(partner(banner).getUserId(), NotificationType.BANNER, "Banner bị tạm dừng",
                "Banner \"" + banner.getTitle() + "\" bị tạm dừng. Phí cố định của kỳ vẫn được tính.", null);
    }

    @Override
    @Transactional
    public void resumeBanner(Long adminId, Long bannerId) {
        AdBanner banner = banner(bannerId);
        if (banner.getStatus() != AdEnums.BannerStatus.PAUSED) {
            throw new AdRuleException("Chỉ chạy lại được banner đang tạm dừng.");
        }
        Partner partner = partner(banner);
        if (partner.getStatus() == AdEnums.PartnerStatus.BLOCKED) {
            throw new AdRuleException("Đối tác đang có bảng kê quá hạn nên chưa chạy lại được banner.");
        }
        requireFreeSlot(banner);
        banner.setStatus(AdEnums.BannerStatus.RUNNING);
        notifications.notify(partner.getUserId(), NotificationType.BANNER, "Banner chạy lại",
                "Banner \"" + banner.getTitle() + "\" đã chạy lại.", null);
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.RevenueReport revenue(int months) {
        int n = REPORT_MONTHS.contains(months) ? months : DEFAULT_MONTHS;
        YearMonth first = YearMonth.now().minusMonths(n - 1L);
        LocalDateTime from = first.atDay(1).atStartOfDay();
        Map<String, AdReportQuery.MonthRow> issued = byMonth(reports.issuedByMonth(from));
        Map<String, AdReportQuery.MonthRow> collected = byMonth(reports.collectedByMonth(from));

        List<AdViews.RevenueMonth> rows = new ArrayList<>();
        BigDecimal issuedTotal = BigDecimal.ZERO;
        BigDecimal collectedTotal = BigDecimal.ZERO;
        for (int i = n - 1; i >= 0; i--) {
            String key = first.plusMonths(i).toString();
            AdReportQuery.MonthRow in = issued.get(key);
            AdReportQuery.MonthRow out = collected.get(key);
            AdViews.RevenueMonth row = new AdViews.RevenueMonth(key,
                    in == null ? BigDecimal.ZERO : in.getFixedFee(), in == null ? BigDecimal.ZERO : in.getCpc(),
                    in == null ? BigDecimal.ZERO : in.getTotal(),
                    out == null ? BigDecimal.ZERO : out.getFixedFee(), out == null ? BigDecimal.ZERO : out.getCpc(),
                    out == null ? BigDecimal.ZERO : out.getTotal());
            rows.add(row);
            issuedTotal = issuedTotal.add(row.issuedTotal());
            collectedTotal = collectedTotal.add(row.collectedTotal());
        }

        List<AdReportQuery.DebtRow> debts = reports.debts();
        BigDecimal unpaid = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        for (AdReportQuery.DebtRow d : debts) {
            if ("OVERDUE".equals(d.getStatus())) {
                overdue = overdue.add(d.getTotal());
            } else {
                unpaid = unpaid.add(d.getTotal());
            }
        }
        List<AdViews.PlacementStat> placements = reports.placementStats(first.atDay(1)).stream()
                .map(p -> new AdViews.PlacementStat(p.getPlacement(), p.getImpressions(), p.getClicks(), p.getValidClicks(),
                        clickRate(p.getValidClicks(), p.getImpressions())))
                .toList();
        return new AdViews.RevenueReport(n, rows, issuedTotal, collectedTotal, unpaid, overdue,
                reports.runningEstimate(), debts, placements);
    }

    @Override
    @Transactional(readOnly = true)
    public String revenueCsv(int months) {
        StringBuilder csv = new StringBuilder("Tháng,Phát hành - phí cố định,Phát hành - CPC,Phát hành - tổng,Đã thu - phí cố định,Đã thu - CPC,Đã thu - tổng\r\n");
        for (AdViews.RevenueMonth m : revenue(months).rows()) {
            csv.append(m.month()).append(',').append(m.issuedFixed().toPlainString()).append(',').append(m.issuedCpc().toPlainString())
                    .append(',').append(m.issuedTotal().toPlainString()).append(',').append(m.collectedFixed().toPlainString())
                    .append(',').append(m.collectedCpc().toPlainString()).append(',').append(m.collectedTotal().toPlainString()).append("\r\n");
        }
        return csv.toString();
    }

    @Override
    @Transactional(readOnly = true)
    public Resource bannerImage(Long bannerId, boolean pendingVersion) {
        AdBanner banner = banner(bannerId);
        return load(pendingVersion ? banner.getPendingImagePath() : banner.getImagePath());
    }

    @Override
    @Transactional(readOnly = true)
    public Resource paymentReceipt(Long paymentId) {
        AdPayment payment = payments.findById(paymentId).orElseThrow(() -> new NotFoundException("Payment " + paymentId));
        return load(payment.getReceiptImagePath());
    }

    private Resource load(String path) {
        if (path == null) {
            throw new NotFoundException("File");
        }
        try {
            return files.load(path);
        } catch (FileStorageException e) {
            throw new NotFoundException("File " + path);
        }
    }

    private static Map<String, AdReportQuery.MonthRow> byMonth(List<AdReportQuery.MonthRow> rows) {
        Map<String, AdReportQuery.MonthRow> map = new HashMap<>();
        rows.forEach(r -> map.put(r.getMonth(), r));
        return map;
    }

    static String clickRate(long clicks, long impressions) {
        return impressions == 0 ? "–" : String.format(Locale.ROOT, "%.2f%%", clicks * 100.0 / impressions);
    }

    /** At most 5 RUNNING banners per side in one province / city; nationwide banners are counted apart (UC145, UC149). */
    private void requireFreeSlot(AdBanner banner) {
        if (banners.countRunningIn(banner.getPlacement(), banner.getTargetProvince()) >= MAX_RUNNING_PER_SIDE) {
            String where = banner.getTargetProvince() == null ? "toàn quốc" : banner.getTargetProvince();
            throw new AdRuleException("Vị trí này đã đủ " + MAX_RUNNING_PER_SIDE + " banner đang chạy (" + where + ").");
        }
    }

    private static boolean isPendingEdit(AdBanner banner) {
        return banner.isHasPendingChange()
                && (banner.getStatus() == AdEnums.BannerStatus.RUNNING || banner.getStatus() == AdEnums.BannerStatus.PAUSED);
    }

    private static void clearEdit(AdBanner banner) {
        banner.setHasPendingChange(false);
        banner.setPendingTitle(null);
        banner.setPendingTargetUrl(null);
        banner.setPendingImagePath(null);
    }

    private static void review(AdPayment payment, Long adminId, LocalDateTime now, AdEnums.PaymentStatus status, String reason) {
        payment.setStatus(status);
        payment.setReviewedBy(adminId);
        payment.setReviewedAt(now);
        payment.setRejectReason(reason);
    }

    private AdPayment pendingPayment(Long paymentId) {
        AdPayment payment = payments.findById(paymentId).orElseThrow(() -> new NotFoundException("Payment " + paymentId));
        if (payment.getStatus() != AdEnums.PaymentStatus.PENDING) {
            throw new AdRuleException("Khoản thanh toán này đã được xử lý.");
        }
        return payment;
    }

    private AdBanner banner(Long bannerId) {
        return banners.findById(bannerId).orElseThrow(() -> new NotFoundException("Banner " + bannerId));
    }

    private Partner partner(AdBanner banner) {
        return partners.findById(banner.getPartnerId()).orElseThrow(() -> new NotFoundException("Partner " + banner.getPartnerId()));
    }

    private static String reason(String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new AdRuleException("Vui lòng nhập lý do từ chối.");
        }
        if (why.length() > REASON_MAX) {
            throw new AdRuleException("Lý do từ chối tối đa " + REASON_MAX + " ký tự.");
        }
        return why;
    }
}
