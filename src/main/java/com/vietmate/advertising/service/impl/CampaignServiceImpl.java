package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.dto.BannerInput;
import com.vietmate.advertising.dto.CampaignForm;
import com.vietmate.advertising.dto.DisputeForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClickDispute;
import com.vietmate.advertising.entity.AdEnums.BannerStatus;
import com.vietmate.advertising.entity.AdEnums.CampaignStatus;
import com.vietmate.advertising.entity.AdEnums.DisputeStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdClickDisputeRepository;
import com.vietmate.advertising.repository.AdClickRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdStatsQuery;
import com.vietmate.advertising.service.AdClock;
import com.vietmate.advertising.service.AdEligibility;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.CampaignService;
import com.vietmate.advertising.service.PartnerService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.place.service.PlaceStatsService;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CampaignServiceImpl implements CampaignService {

    static final String BANNER_FOLDER = "banners";
    static final Set<Integer> PERIODS = Set.of(7, 30, 90);

    private final PartnerService partnerService;
    private final AdCampaignRepository campaigns;
    private final AdBannerRepository banners;
    private final AdPriceRepository prices;
    private final AdClickRepository clicks;
    private final AdClickDisputeRepository disputes;
    private final AdStatsQuery stats;
    private final AdSelector selector;
    private final FileStorageService files;
    private final PlaceStatsService places;
    private final AdClock clock;

    public CampaignServiceImpl(PartnerService partnerService, AdCampaignRepository campaigns, AdBannerRepository banners,
                               AdPriceRepository prices, AdClickRepository clicks, AdClickDisputeRepository disputes,
                               AdStatsQuery stats, AdSelector selector, FileStorageService files, PlaceStatsService places,
                               AdClock clock) {
        this.partnerService = partnerService;
        this.campaigns = campaigns;
        this.banners = banners;
        this.prices = prices;
        this.clicks = clicks;
        this.disputes = disputes;
        this.stats = stats;
        this.selector = selector;
        this.files = files;
        this.places = places;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> currentPrices() {
        List<AdPrice> list = new ArrayList<>();
        for (Placement p : Placement.values()) {
            prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(p, clock.today()).ifPresent(list::add);
        }
        return list;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> provinces() {
        return places.provinces();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdViews.CampaignRow> myCampaigns(Long userId) {
        Partner partner = partnerService.partnerOf(userId).orElse(null);
        if (partner == null) {
            return List.of();
        }
        LocalDate today = clock.today();
        Map<Placement, AdSelector.Snapshot> snaps = new EnumMap<>(Placement.class);
        List<AdViews.CampaignRow> rows = new ArrayList<>();
        for (AdCampaign c : campaigns.findByPartnerIdOrderByIdDesc(partner.getId())) {
            List<AdBanner> own = banners.findByCampaignIdOrderByIdAsc(c.getId());
            AdSelector.Snapshot snap = snaps.computeIfAbsent(c.getPlacement(), p -> selector.snapshot(p, today));
            AdEligibility.State state = c.getStatus() == CampaignStatus.ACTIVE ? snap.stateOf(c.getId()) : AdEligibility.State.NOT_ACTIVE;
            rows.add(new AdViews.CampaignRow(c, state, (int) own.stream().filter(AdBanner::isLive).count(),
                    (int) own.stream().filter(b -> b.getStatus() == BannerStatus.APPROVED).count(),
                    (int) own.stream().filter(b -> b.getStatus() == BannerStatus.PENDING || b.isHasPendingChange()).count(),
                    snap.price()));
        }
        return rows;
    }

    @Override
    @Transactional
    public Long create(Long userId, CampaignForm form, List<BannerInput> inputs) {
        Partner partner = activePartner(userId);
        if (!partner.isApproved()) {
            throw new AdRuleException(AdRules.MSG116);   // BR-34: running campaigns keep going, new ones wait
        }
        List<BannerInput> filled = inputs == null ? List.of() : inputs.stream().filter(b -> b != null && !b.isBlank()).toList();
        if (filled.isEmpty()) {
            throw new AdRuleException("Chiến dịch cần ít nhất một banner (tiêu đề, liên kết và ảnh).");
        }
        if (filled.size() > AdRules.MAX_BANNERS) {
            throw new AdRuleException("Mỗi chiến dịch có tối đa 3 banner.");
        }
        for (BannerInput b : filled) {
            checkBanner(b, true);
        }
        AdCampaign c = new AdCampaign();
        c.setPartnerId(partner.getId());
        applyTarget(c, form);
        applySchedule(c, form, true);
        c.setStatus(CampaignStatus.PENDING);
        c = campaigns.save(c);
        for (BannerInput b : filled) {
            AdBanner banner = new AdBanner();
            banner.setCampaignId(c.getId());
            banner.setTitle(b.title().trim());
            banner.setTargetUrl(b.targetUrl().trim());
            banner.setImagePath(store(b.image()));
            banners.save(banner);
        }
        return c.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public CampaignForm editForm(Long userId, Long campaignId) {
        AdCampaign c = own(userId, campaignId);
        CampaignForm f = new CampaignForm();
        f.setName(c.getName());
        f.setPlacement(c.getPlacement());
        f.setTargetProvince(c.getTargetProvince());
        f.setStartDate(c.getStartDate());
        f.setEndDate(c.getEndDate());
        f.setDailyBudget(c.getDailyBudget());
        f.setTotalBudget(c.getTotalBudget());
        return f;
    }

    @Override
    @Transactional
    public void update(Long userId, Long campaignId, CampaignForm form) {
        activePartner(userId);
        AdCampaign c = own(userId, campaignId);
        if (c.getStatus() == CampaignStatus.CANCELLED) {
            throw new AdRuleException("Chiến dịch đã hủy nên không sửa được.");
        }
        boolean neverShown = c.getActivatedAt() == null;
        boolean targetChanged = c.getPlacement() != form.getPlacement()
                || !Objects.equals(c.getTargetProvince(), province(form.getPlacement(), form.getTargetProvince()));
        if (targetChanged && !neverShown) {
            throw new AdRuleException("Chiến dịch đã chạy không đổi được vị trí hoặc tỉnh / thành; hãy tạo chiến dịch mới.");
        }
        applyTarget(c, form);
        applySchedule(c, form, !form.getStartDate().equals(c.getStartDate()));
        if (c.getStatus() == CampaignStatus.ENDED && stillRuns(c, clock.today())) {
            c.setStatus(CampaignStatus.ACTIVE);
            c.setEndedAt(null);
        }
    }

    /** An ended campaign comes back when its end date or total budget was extended (BR-29). */
    static boolean stillRuns(AdCampaign c, LocalDate today) {
        return (c.getEndDate() == null || !c.getEndDate().isBefore(today))
                && (c.getTotalBudget() == null || c.getTotalBudget().compareTo(c.getSpentTotal()) > 0);
    }

    @Override
    @Transactional
    public void pause(Long userId, Long campaignId) {
        AdCampaign c = own(userId, campaignId);
        if (c.getStatus() != CampaignStatus.ACTIVE) {
            throw new AdRuleException("Chỉ tạm dừng được chiến dịch đang hoạt động.");
        }
        c.setStatus(CampaignStatus.PAUSED);
    }

    @Override
    @Transactional
    public void resume(Long userId, Long campaignId) {
        activePartner(userId);
        AdCampaign c = own(userId, campaignId);
        if (c.getStatus() != CampaignStatus.PAUSED) {
            throw new AdRuleException("Chỉ chạy lại được chiến dịch đang tạm dừng.");
        }
        c.setStatus(CampaignStatus.ACTIVE);
    }

    @Override
    @Transactional
    public void cancel(Long userId, Long campaignId) {
        AdCampaign c = own(userId, campaignId);
        if (c.getStatus() == CampaignStatus.CANCELLED) {
            throw new AdRuleException("Chiến dịch này đã hủy.");
        }
        c.setStatus(CampaignStatus.CANCELLED);
        c.setEndedAt(clock.now());
    }

    @Override
    @Transactional
    public void addBanner(Long userId, Long campaignId, BannerInput input) {
        activePartner(userId);
        AdCampaign c = editable(userId, campaignId);
        if (banners.countByCampaignIdAndStatusNot(c.getId(), BannerStatus.REMOVED) >= AdRules.MAX_BANNERS) {
            throw new AdRuleException("Mỗi chiến dịch có tối đa 3 banner.");
        }
        checkBanner(input, true);
        AdBanner b = new AdBanner();
        b.setCampaignId(c.getId());
        b.setTitle(input.title().trim());
        b.setTargetUrl(input.targetUrl().trim());
        b.setImagePath(store(input.image()));
        banners.save(b);
        reopenIfRejected(c);
    }

    @Override
    @Transactional
    public void editBanner(Long userId, Long campaignId, Long bannerId, BannerInput input) {
        activePartner(userId);
        AdCampaign c = editable(userId, campaignId);
        AdBanner b = banner(c, bannerId);
        checkBanner(input, false);
        String title = input.title().trim();
        String url = input.targetUrl().trim();
        boolean newImage = input.image() != null && !input.image().isEmpty();
        switch (b.getStatus()) {
            case PENDING, REJECTED -> {
                b.setTitle(title);
                b.setTargetUrl(url);
                if (newImage) {
                    String old = b.getImagePath();
                    b.setImagePath(store(input.image()));
                    files.delete(old);
                }
                b.setStatus(BannerStatus.PENDING);
                b.setRejectReason(null);
                reopenIfRejected(c);
            }
            case APPROVED -> {
                if (!newImage && title.equals(b.getTitle()) && url.equals(b.getTargetUrl())) {
                    return;
                }
                if (newImage) {
                    if (b.getPendingImagePath() != null) {
                        files.delete(b.getPendingImagePath());
                    }
                    b.setPendingImagePath(store(input.image()));
                }
                b.setPendingTitle(title);
                b.setPendingTargetUrl(url);
                b.setHasPendingChange(true);
                b.setRejectReason(null);
            }
            default -> throw new AdRuleException("Banner đã gỡ nên không sửa được.");
        }
    }

    @Override
    @Transactional
    public void removeBanner(Long userId, Long campaignId, Long bannerId) {
        AdCampaign c = editable(userId, campaignId);
        AdBanner b = banner(c, bannerId);
        if (!b.isLive()) {
            throw new AdRuleException("Banner này đã được gỡ.");
        }
        if (banners.countByCampaignIdAndStatusNot(c.getId(), BannerStatus.REMOVED) <= 1) {
            throw new AdRuleException("Chiến dịch phải còn ít nhất một banner; muốn dừng hẳn thì hãy hủy chiến dịch.");
        }
        b.setStatus(BannerStatus.REMOVED);
        if (b.getPendingImagePath() != null) {
            files.delete(b.getPendingImagePath());
        }
        b.clearPendingChange();
    }

    @Override
    @Transactional(readOnly = true)
    public Resource bannerImage(Long userId, Long bannerId, boolean pendingVersion) {
        AdBanner b = banners.findById(bannerId).orElseThrow(() -> new NotFoundException("Banner " + bannerId));
        own(userId, b.getCampaignId());
        return load(pendingVersion && b.getPendingImagePath() != null ? b.getPendingImagePath() : b.getImagePath());
    }

    Resource load(String path) {
        try {
            return files.load(path);
        } catch (FileStorageException e) {
            throw new NotFoundException("Banner image " + path);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AdViews.CampaignDetail detail(Long userId, Long campaignId, int days) {
        AdCampaign c = own(userId, campaignId);
        Partner partner = partnerService.require(userId);
        int period = PERIODS.contains(days) ? days : 30;
        LocalDate today = clock.today();
        LocalDate from = today.minusDays(period - 1L);
        List<AdBanner> own = banners.findByCampaignIdOrderByIdAsc(c.getId());
        AdSelector.Snapshot snap = selector.snapshot(c.getPlacement(), today);
        AdEligibility.State state = c.getStatus() == CampaignStatus.ACTIVE ? snap.stateOf(c.getId()) : AdEligibility.State.NOT_ACTIVE;

        List<AdViews.DayFigures> perDay = stats.campaignDays(c.getId(), from).stream()
                .map(r -> new AdViews.DayFigures(r.getDay(), figures(r.getImpressions(), r.getClicks(), r.getValidClicks(), r.getSpend())))
                .toList();
        AdViews.Figures total = perDay.stream().map(AdViews.DayFigures::figures).reduce(AdViews.Figures.ZERO, AdViews.Figures::plus);
        Map<Long, AdStatsQuery.BannerRow> byBanner = stats.campaignBanners(c.getId(), from).stream()
                .collect(Collectors.toMap(AdStatsQuery.BannerRow::getBannerId, Function.identity()));
        List<AdViews.BannerFigures> perBanner = own.stream().map(b -> {
            AdStatsQuery.BannerRow r = byBanner.get(b.getId());
            return new AdViews.BannerFigures(b, r == null ? AdViews.Figures.ZERO
                    : figures(r.getImpressions(), r.getClicks(), r.getValidClicks(), r.getSpend()));
        }).toList();
        List<AdViews.ReasonCount> invalid = stats.invalidReasons(c.getId(), from.atStartOfDay()).stream()
                .map(r -> new AdViews.ReasonCount(r.getReason(), r.getClicks())).toList();
        return new AdViews.CampaignDetail(c, partner, state, snap.price(), own, period, total, perDay, perBanner, invalid,
                disputes.findByCampaignIdOrderByIdDesc(c.getId()), c.spentOn(today));
    }

    static AdViews.Figures figures(Long impressions, Long clicks, Long valid, BigDecimal spend) {
        return new AdViews.Figures(n(impressions), n(clicks), n(valid), spend == null ? BigDecimal.ZERO : spend);
    }

    private static long n(Long v) {
        return v == null ? 0 : v;
    }

    @Override
    @Transactional(readOnly = true)
    public String statisticsCsv(Long userId, Long campaignId, int days) {
        AdViews.CampaignDetail d = detail(userId, campaignId, days);
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        StringBuilder sb = new StringBuilder("Ngày,Lượt hiển thị,Lượt nhấp,Nhấp hợp lệ,CTR,Chi phí\r\n");
        for (AdViews.DayFigures r : d.perDay()) {
            sb.append(r.day().format(f)).append(',').append(r.figures().impressions()).append(',').append(r.figures().clicks())
                    .append(',').append(r.figures().validClicks()).append(',').append(r.figures().ctr()).append(',')
                    .append(r.figures().spend().toPlainString()).append("\r\n");
        }
        return sb.toString();
    }

    @Override
    @Transactional
    public void dispute(Long userId, Long campaignId, DisputeForm form) {
        Partner partner = partnerService.require(userId);
        AdCampaign c = own(userId, campaignId);
        LocalDate today = clock.today();
        if (form.getToDate().isBefore(form.getFromDate())) {
            throw new AdRuleException("Ngày kết thúc không được trước ngày bắt đầu.");
        }
        if (form.getFromDate().isBefore(today.minusDays(AdRules.DISPUTE_DAYS)) || form.getToDate().isAfter(today)) {
            throw new AdRuleException(AdRules.MSG112);
        }
        if (disputes.existsByCampaignIdAndStatus(c.getId(), DisputeStatus.PENDING)) {
            throw new AdRuleException("Chiến dịch này đang có một khiếu nại chờ xử lý.");
        }
        BigDecimal charged = clicks.chargedBetween(c.getId(), form.getFromDate().atStartOfDay(), form.getToDate().plusDays(1).atStartOfDay());
        if (charged.signum() <= 0) {
            throw new AdRuleException("Không có phí click nào trong những ngày đã chọn.");
        }
        AdClickDispute d = new AdClickDispute();
        d.setPartnerId(partner.getId());
        d.setCampaignId(c.getId());
        d.setFromDate(form.getFromDate());
        d.setToDate(form.getToDate());
        d.setContent(form.getContent().trim());
        d.setChargedAmount(charged);
        d.setCreatedAt(clock.now());
        disputes.save(d);
    }

    // ------------------------------------------------------------------ helpers

    private Partner activePartner(Long userId) {
        Partner p = partnerService.require(userId);
        if (!p.isActive()) {
            throw new AdRuleException(AdRules.MSG109);
        }
        return p;
    }

    private AdCampaign own(Long userId, Long campaignId) {
        Partner p = partnerService.require(userId);
        AdCampaign c = campaigns.findById(campaignId).orElseThrow(() -> new NotFoundException("Campaign " + campaignId));
        if (!c.getPartnerId().equals(p.getId())) {
            throw new AccessDeniedException("Campaign " + campaignId + " belongs to another partner");
        }
        return c;
    }

    private AdCampaign editable(Long userId, Long campaignId) {
        AdCampaign c = own(userId, campaignId);
        if (c.getStatus() == CampaignStatus.CANCELLED) {
            throw new AdRuleException("Chiến dịch đã hủy nên không sửa được.");
        }
        return c;
    }

    private AdBanner banner(AdCampaign c, Long bannerId) {
        AdBanner b = banners.findById(bannerId).orElseThrow(() -> new NotFoundException("Banner " + bannerId));
        if (!b.getCampaignId().equals(c.getId())) {
            throw new NotFoundException("Banner " + bannerId);
        }
        return b;
    }

    private void reopenIfRejected(AdCampaign c) {
        if (c.getStatus() == CampaignStatus.REJECTED) {
            c.setStatus(CampaignStatus.PENDING);
        }
    }

    private void applyTarget(AdCampaign c, CampaignForm f) {
        c.setName(f.getName().trim());
        c.setPlacement(f.getPlacement());
        c.setTargetProvince(province(f.getPlacement(), f.getTargetProvince()));
    }

    /** BR-29 budget and dates; MSG108 for the budgets. */
    private void applySchedule(AdCampaign c, CampaignForm f, boolean startChanged) {
        LocalDate today = clock.today();
        BigDecimal daily = f.getDailyBudget();
        BigDecimal total = f.getTotalBudget();
        if (daily == null || daily.compareTo(AdRules.MIN_DAILY_BUDGET) < 0 || (total != null && total.compareTo(daily) < 0)) {
            throw new AdRuleException(AdRules.MSG108);
        }
        if (startChanged && f.getStartDate().isBefore(today)) {
            throw new AdRuleException("Ngày bắt đầu phải từ hôm nay trở đi.");
        }
        if (f.getEndDate() != null && f.getEndDate().isBefore(f.getStartDate())) {
            throw new AdRuleException("Ngày kết thúc không được trước ngày bắt đầu.");
        }
        if (f.getEndDate() != null && f.getEndDate().isBefore(today)) {
            throw new AdRuleException("Ngày kết thúc phải từ hôm nay trở đi.");
        }
        c.setStartDate(f.getStartDate());
        c.setEndDate(f.getEndDate());
        c.setDailyBudget(daily);
        c.setTotalBudget(total);
    }

    /** HOME is nationwide only; PROVINCE takes a province / city of the place database or empty = nationwide. */
    private String province(Placement placement, String value) {
        String p = value == null ? "" : value.trim();
        if (placement == Placement.HOME) {
            if (!p.isEmpty()) {
                throw new AdRuleException("Banner trang chủ chỉ chạy toàn quốc; hãy chọn vị trí trang theo tỉnh để nhắm một tỉnh / thành.");
            }
            return null;
        }
        if (p.isEmpty()) {
            return null;
        }
        if (!places.provinces().contains(p)) {
            throw new AdRuleException("Tỉnh / thành không có trong danh sách.");
        }
        return p;
    }

    /** BR-29: title at most 60 characters, an http / https link outside VietMate and on creation an image. */
    static void checkBanner(BannerInput b, boolean imageRequired) {
        if (b == null || b.title() == null || b.title().isBlank()) {
            throw new AdRuleException("Hãy nhập tiêu đề banner.");
        }
        if (b.title().trim().length() > AdRules.TITLE_MAX) {
            throw new AdRuleException("Tiêu đề banner tối đa 60 ký tự.");
        }
        checkUrl(b.targetUrl());
        if (imageRequired && (b.image() == null || b.image().isEmpty())) {
            throw new AdRuleException("Hãy chọn ảnh cho banner \"" + b.title().trim() + "\" (JPG, PNG hoặc WebP, tối đa 2 MB).");
        }
    }

    static void checkUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.length() > 500) {
            throw new AdRuleException("Liên kết tối đa 500 ký tự.");
        }
        String host;
        try {
            URI uri = URI.create(u);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new IllegalArgumentException();
            }
            host = uri.getHost();
        } catch (IllegalArgumentException e) {
            throw new AdRuleException("Liên kết phải là một địa chỉ http:// hoặc https:// hợp lệ.");
        }
        if (host == null || host.isBlank()) {
            throw new AdRuleException("Liên kết phải là một địa chỉ http:// hoặc https:// hợp lệ.");
        }
        if (host.toLowerCase(Locale.ROOT).contains("vietmate")) {
            throw new AdRuleException("Liên kết của banner phải dẫn tới trang của đối tác, không trỏ vào VietMate.");
        }
    }

    private String store(MultipartFile image) {
        try {
            return files.store(image, BANNER_FOLDER, AdRules.BANNER_IMAGE).path();
        } catch (FileStorageException e) {
            throw new AdRuleException(e.getMessage() + " Ảnh banner phải là JPG, PNG hoặc WebP, tối đa 2 MB.");
        }
    }
}
