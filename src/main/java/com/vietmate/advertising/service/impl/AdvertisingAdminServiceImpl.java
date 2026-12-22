package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClickDispute;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdEnums.DisputeStatus;
import com.vietmate.advertising.entity.AdEnums.TopUpStatus;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdClickDisputeRepository;
import com.vietmate.advertising.repository.AdClickRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdStatsQuery;
import com.vietmate.advertising.repository.AdTopUpRepository;
import com.vietmate.advertising.repository.AdWalletTransactionRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdClock;
import com.vietmate.advertising.service.AdEligibility;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.AdvertisingAdminService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.core.io.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@PreAuthorize("hasRole('ADMIN')")
public class AdvertisingAdminServiceImpl implements AdvertisingAdminService {

    /** Marks campaigns suspended by a partner lock, so that unlocking runs them again (UC152). */
    static final String LOCK_PREFIX = "Đối tác bị khóa: ";
    private static final Set<Integer> REPORT_MONTHS = Set.of(3, 6, 12);

    private final PartnerRepository partners;
    private final AdPriceRepository prices;
    private final AdCampaignRepository campaigns;
    private final AdBannerRepository banners;
    private final AdTopUpRepository topUps;
    private final AdClickRepository clicks;
    private final AdClickDisputeRepository disputes;
    private final AdWalletTransactionRepository transactions;
    private final AdStatsQuery stats;
    private final AdSelector selector;
    private final WalletLedger ledger;
    private final NotificationService notifications;
    private final FileStorageService files;
    private final CurrentUserService users;
    private final AdClock clock;

    public AdvertisingAdminServiceImpl(PartnerRepository partners, AdPriceRepository prices, AdCampaignRepository campaigns,
                                       AdBannerRepository banners, AdTopUpRepository topUps, AdClickRepository clicks,
                                       AdClickDisputeRepository disputes, AdWalletTransactionRepository transactions,
                                       AdStatsQuery stats, AdSelector selector, WalletLedger ledger,
                                       NotificationService notifications, FileStorageService files, CurrentUserService users,
                                       AdClock clock) {
        this.partners = partners;
        this.prices = prices;
        this.campaigns = campaigns;
        this.banners = banners;
        this.topUps = topUps;
        this.clicks = clicks;
        this.disputes = disputes;
        this.transactions = transactions;
        this.stats = stats;
        this.selector = selector;
        this.ledger = ledger;
        this.notifications = notifications;
        this.files = files;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.Todo todo() {
        return new AdViews.Todo(banners.countReviewQueue(), topUps.countByStatusAndReportedAtIsNotNull(TopUpStatus.PENDING),
                disputes.countByStatus(DisputeStatus.PENDING), partners.countByVerificationStatus(AdEnums.PartnerVerification.PENDING));
    }

    // ------------------------------------------------------------------ UC144 prices

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> prices() {
        return prices.findAllByOrderByEffectiveFromDescPlacementAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> currentPrices() {
        List<AdPrice> list = new ArrayList<>();
        for (AdEnums.Placement p : AdEnums.Placement.values()) {
            prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(p, clock.today()).ifPresent(list::add);
        }
        return list;
    }

    @Override
    @Transactional
    public void addPrice(Long adminId, AdPriceForm form) {
        if (form.getEffectiveFrom().isBefore(clock.today())) {
            throw new AdRuleException("Ngày hiệu lực phải từ hôm nay trở đi để không làm thay đổi giá của các lượt nhấp đã tính.");
        }
        if (prices.existsByPlacementAndEffectiveFrom(form.getPlacement(), form.getEffectiveFrom())) {
            throw new AdRuleException("Vị trí này đã có giá cho ngày hiệu lực đã chọn.");
        }
        prices.save(new AdPrice(form.getPlacement(), form.getCpcPrice(), form.getEffectiveFrom(), adminId));
    }

    // ------------------------------------------------------------------ UC145 / UC146 banners

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.BannerReview> bannersToReview() {
        List<AdBanner> queue = banners.reviewQueue();
        Map<Long, AdCampaign> byId = campaigns.findAllById(queue.stream().map(AdBanner::getCampaignId).distinct().toList())
                .stream().collect(Collectors.toMap(AdCampaign::getId, Function.identity()));
        Map<Long, Partner> partnerById = partnersOf(byId.values().stream().map(AdCampaign::getPartnerId).toList());
        return queue.stream().filter(b -> byId.containsKey(b.getCampaignId()))
                .map(b -> {
                    AdCampaign c = byId.get(b.getCampaignId());
                    return new AdViews.BannerReview(b, c, partnerById.get(c.getPartnerId()));
                }).toList();
    }

    @Override
    @Transactional
    public void approveBanner(Long adminId, Long bannerId) {
        AdBanner b = banner(bannerId);
        AdCampaign c = campaign(b.getCampaignId());
        Partner p = findPartner(c.getPartnerId());
        LocalDateTime now = clock.now();
        if (b.getStatus() == BannerStatus.PENDING) {
            b.setStatus(BannerStatus.APPROVED);
            if (c.getStatus() == CampaignStatus.PENDING) {
                c.setStatus(CampaignStatus.ACTIVE);
                if (c.getActivatedAt() == null) {
                    c.setActivatedAt(now);
                }
            }
        } else if (b.getStatus() == BannerStatus.APPROVED && b.isHasPendingChange()) {
            String oldImage = b.getImagePath();
            boolean newImage = b.getPendingImagePath() != null;
            b.applyPendingChange();
            if (newImage) {
                files.delete(oldImage);
            }
        } else {
            throw new AdRuleException("Banner này không còn chờ duyệt.");
        }
        b.setReviewedBy(adminId);
        b.setReviewedAt(now);
        b.setRejectReason(null);
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Banner đã được duyệt",
                "Banner \"" + b.getTitle() + "\" của chiến dịch \"" + c.getName() + "\" đã được duyệt.", "/campaigns/" + c.getId());
    }

    @Override
    @Transactional
    public void rejectBanner(Long adminId, Long bannerId, String reason) {
        String why = reason(reason);
        AdBanner b = banner(bannerId);
        AdCampaign c = campaign(b.getCampaignId());
        Partner p = findPartner(c.getPartnerId());
        String title;
        if (b.getStatus() == BannerStatus.PENDING) {
            title = b.getTitle();
            b.setStatus(BannerStatus.REJECTED);
            if (c.getStatus() == CampaignStatus.PENDING && banners.countByCampaignIdAndStatusIn(c.getId(),
                    List.of(BannerStatus.PENDING, BannerStatus.APPROVED)) == 0) {
                c.setStatus(CampaignStatus.REJECTED);
            }
        } else if (b.getStatus() == BannerStatus.APPROVED && b.isHasPendingChange()) {
            title = b.getPendingTitle() != null ? b.getPendingTitle() : b.getTitle();
            if (b.getPendingImagePath() != null) {
                files.delete(b.getPendingImagePath());
            }
            b.clearPendingChange();
        } else {
            throw new AdRuleException("Banner này không còn chờ duyệt.");
        }
        b.setRejectReason(why);
        b.setReviewedBy(adminId);
        b.setReviewedAt(clock.now());
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Banner bị từ chối",
                "Banner \"" + title + "\" bị từ chối: " + why, "/campaigns/" + c.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public Resource bannerImage(Long bannerId, boolean pendingVersion) {
        AdBanner b = banner(bannerId);
        return load(pendingVersion && b.getPendingImagePath() != null ? b.getPendingImagePath() : b.getImagePath());
    }

    // ------------------------------------------------------------------ UC147 / UC148 top-ups

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.TopUpReview> topUpsToReview() {
        List<AdTopUp> queue = topUps.findByStatusAndReportedAtIsNotNullOrderByReportedAtAsc(TopUpStatus.PENDING);
        Map<Long, Partner> byId = partnersOf(queue.stream().map(AdTopUp::getPartnerId).toList());
        return queue.stream().map(t -> new AdViews.TopUpReview(t, byId.get(t.getPartnerId()),
                t.getBankReference() != null && topUps.existsByApprovedReference(t.getBankReference()))).toList();
    }

    @Override
    @Transactional
    public void approveTopUp(Long adminId, Long topUpId, BigDecimal receivedAmount) {
        AdTopUp t = topUps.findForUpdate(topUpId).orElseThrow(() -> new NotFoundException("Top-up " + topUpId));
        if (t.getStatus() != TopUpStatus.PENDING || !t.isReported()) {
            throw new AdRuleException("Lần nạp này chưa được báo chuyển khoản hoặc đã được xử lý.");
        }
        if (topUps.existsByApprovedReference(t.getBankReference())) {
            throw new AdRuleException(AdRules.MSG107);
        }
        BigDecimal received = receivedAmount == null ? t.getAmount() : receivedAmount;
        if (received.signum() <= 0 || received.stripTrailingZeros().scale() > 0) {
            throw new AdRuleException("Số tiền thực nhận phải là số nguyên dương.");
        }
        if (received.compareTo(new BigDecimal("999999999999")) > 0) {
            throw new AdRuleException("Số tiền thực nhận tối đa 12 chữ số.");
        }
        LocalDateTime now = clock.now();
        Partner p = ledger.lock(t.getPartnerId());
        t.setStatus(TopUpStatus.APPROVED);
        t.setReceivedAmount(received);
        t.setApprovedReference(t.getBankReference());
        t.setReviewedBy(adminId);
        t.setReviewedAt(now);
        topUps.saveAndFlush(t);
        Long id = t.getId();
        ledger.post(p, AdEnums.TransactionType.TOP_UP, received, now, tx -> tx.topUp(id).by(adminId));
        p.setLowBalanceAlertedOn(null);
        notifications.notify(p.getUserId(), NotificationType.AD_PAYMENT, "Nạp tiền thành công",
                "Ví quảng cáo đã được cộng " + money(received) + " (" + t.getTransferCode() + "). Số dư: " + money(p.getWalletBalance()) + ".",
                "/wallet");
    }

    @Override
    @Transactional
    public void rejectTopUp(Long adminId, Long topUpId, String reason) {
        String why = reason(reason);
        AdTopUp t = topUps.findForUpdate(topUpId).orElseThrow(() -> new NotFoundException("Top-up " + topUpId));
        if (t.getStatus() != TopUpStatus.PENDING) {
            throw new AdRuleException("Lần nạp này đã được xử lý.");
        }
        t.setStatus(TopUpStatus.REJECTED);
        t.setRejectReason(why);
        t.setReviewedBy(adminId);
        t.setReviewedAt(clock.now());
        notifications.notify(findPartner(t.getPartnerId()).getUserId(), NotificationType.AD_PAYMENT, "Nạp tiền bị từ chối",
                "Yêu cầu nạp " + money(t.getAmount()) + " (" + t.getTransferCode() + ") bị từ chối: " + why, "/wallet");
    }

    @Override
    @Transactional(readOnly = true)
    public Resource receipt(Long topUpId) {
        AdTopUp t = topUps.findById(topUpId).orElseThrow(() -> new NotFoundException("Top-up " + topUpId));
        if (t.getReceiptImagePath() == null) {
            throw new NotFoundException("Receipt " + topUpId);
        }
        return load(t.getReceiptImagePath());
    }

    // ------------------------------------------------------------------ UC149 campaigns

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.AdminCampaign> campaigns() {
        return adminRows(campaigns.findAllByOrderByIdDesc());
    }

    private List<AdViews.AdminCampaign> adminRows(List<AdCampaign> list) {
        Map<Long, Partner> byId = partnersOf(list.stream().map(AdCampaign::getPartnerId).toList());
        Map<AdEnums.Placement, AdSelector.Snapshot> snaps = new EnumMap<>(AdEnums.Placement.class);
        return list.stream().map(c -> {
            AdEligibility.State s = c.getStatus() == CampaignStatus.ACTIVE
                    ? snaps.computeIfAbsent(c.getPlacement(), pl -> selector.snapshot(pl, clock.today())).stateOf(c.getId())
                    : AdEligibility.State.NOT_ACTIVE;
            return new AdViews.AdminCampaign(c, byId.get(c.getPartnerId()), s);
        }).toList();
    }

    @Override
    @Transactional
    public void suspendCampaign(Long adminId, Long campaignId, String reason) {
        String why = reason(reason);
        AdCampaign c = campaign(campaignId);
        if (c.getStatus() != CampaignStatus.ACTIVE && c.getStatus() != CampaignStatus.PAUSED) {
            throw new AdRuleException("Chỉ tạm ngưng được chiến dịch đang hoạt động hoặc đang tạm dừng.");
        }
        c.setStatus(CampaignStatus.SUSPENDED);
        c.setSuspendedReason(why);
        notifications.notify(findPartner(c.getPartnerId()).getUserId(), NotificationType.BANNER, "Chiến dịch bị tạm ngưng",
                "Chiến dịch \"" + c.getName() + "\" bị Admin tạm ngưng: " + why, "/campaigns/" + c.getId());
    }

    @Override
    @Transactional
    public void reinstateCampaign(Long adminId, Long campaignId) {
        AdCampaign c = campaign(campaignId);
        if (c.getStatus() != CampaignStatus.SUSPENDED) {
            throw new AdRuleException("Chiến dịch này không bị tạm ngưng.");
        }
        Partner p = findPartner(c.getPartnerId());
        if (!p.isActive()) {
            throw new AdRuleException("Đối tác đang bị khóa; hãy mở khóa đối tác trước.");
        }
        c.setStatus(CampaignStatus.ACTIVE);
        c.setSuspendedReason(null);
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Chiến dịch chạy lại",
                "Chiến dịch \"" + c.getName() + "\" đã được Admin mở lại.", "/campaigns/" + c.getId());
    }

    // ------------------------------------------------------------------ UC151 / UC152 partners

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.PartnerSummary> partners() {
        Map<Long, AdStatsQuery.PartnerRow> figures = stats.partnerFigures().stream()
                .collect(Collectors.toMap(AdStatsQuery.PartnerRow::getId, Function.identity()));
        return partners.findAllByOrderByCreatedAtDesc().stream().map(p -> {
            AdStatsQuery.PartnerRow r = figures.get(p.getId());
            return new AdViews.PartnerSummary(p, r == null ? 0 : r.getCampaigns(), r == null ? 0 : r.getActiveCampaigns(),
                    r == null ? BigDecimal.ZERO : r.getSpent());
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.PartnerDetail partner(Long partnerId) {
        Partner p = findPartner(partnerId);
        var owner = users.brief(p.getUserId());
        return new AdViews.PartnerDetail(p, owner.fullName(), owner.email(),
                adminRows(campaigns.findByPartnerIdOrderByIdDesc(p.getId())), topUps.findByPartnerIdOrderByIdDesc(p.getId()),
                transactions.findTop20ByPartnerIdOrderByIdDesc(p.getId()));
    }

    // ------------------------------------------------------------------ UC155 / UC156 partner documents (BR-34)

    @Override
    @Transactional(readOnly = true)
    public List<Partner> partnersToReview() {
        return partners.findByVerificationStatusOrderByIdAsc(AdEnums.PartnerVerification.PENDING);
    }

    @Override
    @Transactional
    public void approvePartner(Long adminId, Long partnerId) {
        Partner p = pendingPartner(partnerId);
        p.setVerificationStatus(AdEnums.PartnerVerification.APPROVED);
        p.setReviewedBy(adminId);
        p.setReviewedAt(clock.now());
        p.setRejectReason(null);
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Hồ sơ đối tác đã được duyệt",
                "Mã số thuế và giấy phép kinh doanh của \"" + p.getBusinessName() + "\" đã được duyệt. Bạn có thể nạp tiền và tạo chiến dịch.",
                "/wallet");
    }

    @Override
    @Transactional
    public void rejectPartner(Long adminId, Long partnerId, String reason) {
        String why = reason(reason);
        Partner p = pendingPartner(partnerId);
        p.setVerificationStatus(AdEnums.PartnerVerification.REJECTED);
        p.setReviewedBy(adminId);
        p.setReviewedAt(clock.now());
        p.setRejectReason(why);
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Hồ sơ đối tác bị từ chối",
                "Hồ sơ đối tác \"" + p.getBusinessName() + "\" bị từ chối: " + why + ". Hãy sửa mã số thuế hoặc giấy phép rồi lưu lại hồ sơ.",
                "/partner-profile");
    }

    @Override
    @Transactional(readOnly = true)
    public Resource partnerLicence(Long partnerId) {
        return load(findPartner(partnerId).getLicencePath());
    }

    private Partner pendingPartner(Long partnerId) {
        Partner p = findPartner(partnerId);
        if (p.getVerificationStatus() != AdEnums.PartnerVerification.PENDING) {
            throw new AdRuleException("Hồ sơ đối tác này không ở trạng thái chờ duyệt.");
        }
        return p;
    }

    @Override
    @Transactional
    public void lockPartner(Long adminId, Long partnerId, String reason) {
        String why = reason(reason);
        Partner p = ledger.lock(partnerId);
        if (!p.isActive()) {
            throw new AdRuleException("Đối tác này đã bị khóa.");
        }
        p.setStatus(AdEnums.PartnerStatus.LOCKED);
        p.setLockedReason(why);
        for (AdCampaign c : campaigns.findByPartnerIdAndStatusIn(p.getId(), List.of(CampaignStatus.ACTIVE, CampaignStatus.PAUSED))) {
            c.setStatus(CampaignStatus.SUSPENDED);
            c.setSuspendedReason(cut(LOCK_PREFIX + why));
        }
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Tài khoản đối tác bị khóa",
                "Tài khoản đối tác \"" + p.getBusinessName() + "\" bị khóa: " + why + ". Các chiến dịch đã tạm ngưng; số dư ví vẫn được giữ.",
                "/campaigns");
    }

    @Override
    @Transactional
    public void unlockPartner(Long adminId, Long partnerId) {
        Partner p = ledger.lock(partnerId);
        if (p.isActive()) {
            throw new AdRuleException("Đối tác này không bị khóa.");
        }
        p.setStatus(AdEnums.PartnerStatus.ACTIVE);
        p.setLockedReason(null);
        for (AdCampaign c : campaigns.findByPartnerIdAndStatusIn(p.getId(), List.of(CampaignStatus.SUSPENDED))) {
            if (c.getSuspendedReason() != null && c.getSuspendedReason().startsWith(LOCK_PREFIX)) {
                c.setStatus(CampaignStatus.ACTIVE);
                c.setSuspendedReason(null);
            }
        }
        notifications.notify(p.getUserId(), NotificationType.BANNER, "Tài khoản đối tác đã mở khóa",
                "Tài khoản đối tác \"" + p.getBusinessName() + "\" đã được mở khóa.", "/campaigns");
    }

    @Override
    @Transactional
    public void adjustWallet(Long adminId, Long partnerId, BigDecimal amount, String reason) {
        String why = reason(reason);
        if (amount == null || amount.signum() == 0 || amount.stripTrailingZeros().scale() > 0) {
            throw new AdRuleException("Số tiền điều chỉnh phải là số nguyên khác 0.");
        }
        if (amount.abs().compareTo(new BigDecimal("999999999999")) > 0) {
            throw new AdRuleException("Số tiền điều chỉnh tối đa 12 chữ số.");
        }
        Partner p = ledger.lock(partnerId);
        ledger.post(p, AdEnums.TransactionType.ADJUSTMENT, amount, clock.now(), tx -> tx.note(why).by(adminId));
        notifications.notify(p.getUserId(), NotificationType.AD_PAYMENT, "Điều chỉnh ví quảng cáo",
                "Ví quảng cáo được điều chỉnh " + (amount.signum() > 0 ? "+" : "") + money(amount) + ": " + why
                        + ". Số dư: " + money(p.getWalletBalance()) + ".", "/wallet");
    }

    // ------------------------------------------------------------------ UC154 disputes

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.DisputeReview> disputes() {
        List<AdClickDispute> list = new ArrayList<>(disputes.findByStatusOrderByIdAsc(DisputeStatus.PENDING));
        list.addAll(disputes.findTop50ByStatusNotOrderByIdDesc(DisputeStatus.PENDING));
        Map<Long, AdCampaign> byId = campaigns.findAllById(list.stream().map(AdClickDispute::getCampaignId).distinct().toList())
                .stream().collect(Collectors.toMap(AdCampaign::getId, Function.identity()));
        Map<Long, Partner> partnerById = partnersOf(list.stream().map(AdClickDispute::getPartnerId).toList());
        return list.stream().map(d -> new AdViews.DisputeReview(d, byId.get(d.getCampaignId()), partnerById.get(d.getPartnerId()),
                d.getStatus() == DisputeStatus.PENDING
                        ? clicks.findByCampaignIdAndClickedAtGreaterThanEqualAndClickedAtLessThanOrderByClickedAtDesc(
                                d.getCampaignId(), d.getFromDate().atStartOfDay(), d.getToDate().plusDays(1).atStartOfDay())
                        : List.of())).toList();
    }

    @Override
    @Transactional
    public void acceptDispute(Long adminId, Long disputeId, BigDecimal refund, String note) {
        String why = reason(note);
        AdClickDispute d = pendingDispute(disputeId);
        if (refund == null || refund.signum() <= 0 || refund.stripTrailingZeros().scale() > 0) {
            throw new AdRuleException("Số tiền hoàn phải là số nguyên dương.");
        }
        if (refund.compareTo(d.getChargedAmount()) > 0) {
            throw new AdRuleException("Số tiền hoàn không được vượt số đã trừ trong những ngày khiếu nại ("
                    + money(d.getChargedAmount()) + ", BR-32).");
        }
        LocalDateTime now = clock.now();
        Partner p = ledger.lock(d.getPartnerId());
        d.setStatus(DisputeStatus.ACCEPTED);
        d.setRefundAmount(refund);
        d.setAdminNote(why);
        d.setReviewedBy(adminId);
        d.setReviewedAt(now);
        disputes.saveAndFlush(d);
        Long id = d.getId();
        ledger.post(p, AdEnums.TransactionType.ADJUSTMENT, refund, now,
                tx -> tx.dispute(id).note(cut("Hoàn phí click theo khiếu nại #" + id + ": " + why)).by(adminId));
        notifications.notify(p.getUserId(), NotificationType.AD_PAYMENT, "Khiếu nại được chấp nhận",
                "Ví quảng cáo được hoàn " + money(refund) + ": " + why, "/campaigns/" + d.getCampaignId());
    }

    @Override
    @Transactional
    public void rejectDispute(Long adminId, Long disputeId, String note) {
        String why = reason(note);
        AdClickDispute d = pendingDispute(disputeId);
        d.setStatus(DisputeStatus.REJECTED);
        d.setAdminNote(why);
        d.setReviewedBy(adminId);
        d.setReviewedAt(clock.now());
        notifications.notify(findPartner(d.getPartnerId()).getUserId(), NotificationType.AD_PAYMENT, "Khiếu nại bị từ chối",
                "Khiếu nại phí click #" + d.getId() + " bị từ chối: " + why, "/campaigns/" + d.getCampaignId());
    }

    // ------------------------------------------------------------------ UC150 report (BR-33)

    @Override
    @Transactional(readOnly = true)
    public AdViews.Report report(int months) {
        int period = REPORT_MONTHS.contains(months) ? months : 6;
        YearMonth current = YearMonth.from(clock.today());
        LocalDateTime from = current.minusMonths(period - 1L).atDay(1).atStartOfDay();
        Map<String, BigDecimal> charges = byMonth(stats.chargesByMonth(from));
        Map<String, BigDecimal> refunds = byMonth(stats.refundsByMonth(from));
        Map<String, BigDecimal> received = byMonth(stats.receivedByMonth(from));
        List<AdViews.Month> rows = new ArrayList<>();
        for (int i = period - 1; i >= 0; i--) {
            String key = current.minusMonths(i).toString();
            rows.add(new AdViews.Month(key, charges.getOrDefault(key, BigDecimal.ZERO), refunds.getOrDefault(key, BigDecimal.ZERO),
                    received.getOrDefault(key, BigDecimal.ZERO)));
        }
        BigDecimal revenue = rows.stream().map(AdViews.Month::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal receivedTotal = rows.stream().map(AdViews.Month::received).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<AdViews.Group> groups = stats.revenueByGroup(from).stream()
                .map(g -> new AdViews.Group(g.getPlacement(), g.getProvince(), g.getValidClicks(), g.getRevenue())).toList();
        List<AdViews.ReasonCount> reasons = stats.allInvalidReasons(from).stream()
                .map(r -> new AdViews.ReasonCount(r.getReason(), r.getClicks())).toList();
        List<AdViews.Slot> slots = stats.activeSlots().stream()
                .map(s -> new AdViews.Slot(s.getPlacement(), s.getProvince(), s.getCampaigns())).toList();
        LocalDateTime now = clock.now();
        return new AdViews.Report(period, rows, revenue, receivedTotal, partners.sumBalances(), groups, stats.countClicks(from),
                stats.countInvalidClicks(from), reasons, slots, todo(), stats.bannerWaitHours(now), stats.topUpWaitHours(now),
                currentPrices());
    }

    @Override
    @Transactional(readOnly = true)
    public String reportCsv(int months) {
        AdViews.Report r = report(months);
        StringBuilder sb = new StringBuilder("Tháng,Tiền trừ theo click,Tiền hoàn,Doanh thu ghi nhận,Tiền nạp đã nhận\r\n");
        for (AdViews.Month m : r.rows()) {
            sb.append(m.month()).append(',').append(m.charges().toPlainString()).append(',').append(m.refunds().toPlainString())
                    .append(',').append(m.revenue().toPlainString()).append(',').append(m.received().toPlainString()).append("\r\n");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, BigDecimal> byMonth(List<AdStatsQuery.MonthRow> rows) {
        Map<String, BigDecimal> map = new HashMap<>();
        for (AdStatsQuery.MonthRow r : rows) {
            map.put(r.getMonth(), r.getAmount() == null ? BigDecimal.ZERO : r.getAmount());
        }
        return map;
    }

    private Map<Long, Partner> partnersOf(List<Long> ids) {
        return partners.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Partner::getId, Function.identity()));
    }

    private AdClickDispute pendingDispute(Long id) {
        AdClickDispute d = disputes.findById(id).orElseThrow(() -> new NotFoundException("Dispute " + id));
        if (d.getStatus() != DisputeStatus.PENDING) {
            throw new AdRuleException("Khiếu nại này đã được xử lý.");
        }
        return d;
    }

    private AdBanner banner(Long id) {
        return banners.findById(id).orElseThrow(() -> new NotFoundException("Banner " + id));
    }

    private AdCampaign campaign(Long id) {
        return campaigns.findById(id).orElseThrow(() -> new NotFoundException("Campaign " + id));
    }

    private Partner findPartner(Long id) {
        return partners.findById(id).orElseThrow(() -> new NotFoundException("Partner " + id));
    }

    private Resource load(String path) {
        try {
            return files.load(path);
        } catch (FileStorageException e) {
            throw new NotFoundException("File " + path);
        }
    }

    static String reason(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new AdRuleException("Vui lòng nhập lý do.");
        }
        if (r.length() > AdRules.REASON_MAX) {
            throw new AdRuleException("Lý do tối đa 500 ký tự.");
        }
        return r;
    }

    static String cut(String s) {
        return s.length() <= AdRules.REASON_MAX ? s : s.substring(0, AdRules.REASON_MAX);
    }

    static String money(BigDecimal v) {
        return String.format(java.util.Locale.ROOT, "%,d", v.longValue()).replace(',', '.') + " đ";
    }
}
