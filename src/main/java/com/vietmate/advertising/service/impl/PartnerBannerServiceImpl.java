package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.BannerForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.AdStatementRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerBannerService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.place.service.PlaceStatsService;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
public class PartnerBannerServiceImpl implements PartnerBannerService {

    static final String FOLDER = "banners";
    private static final int MAX_PROVINCES = 200;

    private final PartnerRepository partners;
    private final AdBannerRepository banners;
    private final AdPriceRepository prices;
    private final AdStatementRepository statements;
    private final FileStorageService files;
    private final PlaceStatsService placeStats;
    private final Clock clock;

    public PartnerBannerServiceImpl(PartnerRepository partners, AdBannerRepository banners, AdPriceRepository prices,
                                    AdStatementRepository statements, FileStorageService files,
                                    PlaceStatsService placeStats, Optional<Clock> clock) {
        this.partners = partners;
        this.banners = banners;
        this.prices = prices;
        this.statements = statements;
        this.files = files;
        this.placeStats = placeStats;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Partner> partnerOf(Long userId) {
        return partners.findByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdPrice> currentPrices() {
        List<AdPrice> current = new ArrayList<>();
        for (AdEnums.Placement p : AdEnums.Placement.values()) {
            prices.findFirstByPlacementAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(p, LocalDate.now(clock))
                    .ifPresent(current::add);
        }
        return current;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> provinces() {
        return placeStats.stats(MAX_PROVINCES).topProvinces().stream()
                .map(PlaceStatsService.ProvinceCount::province).filter(Objects::nonNull).sorted().toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdBanner> myBanners(Long userId) {
        return partnerOf(userId).map(p -> banners.findByPartnerIdOrderByIdDesc(p.getId())).orElse(List.of());
    }

    @Override
    @Transactional
    public Long submit(Long userId, BannerForm form, MultipartFile image) {
        Partner partner = requirePartner(userId);
        if (partner.getStatus() == AdEnums.PartnerStatus.BLOCKED) {
            throw new AdRuleException("Bạn có bảng kê quá hạn nên chưa gửi được banner mới cho đến khi thanh toán xong (BF-05).");
        }
        if (!form.isAcceptTerms()) {
            throw new AdRuleException("Bạn cần đồng ý điều khoản thanh toán: phí cố định mỗi kỳ 30 ngày và tiền CPC trả sau, hạn 7 ngày sau khi hết kỳ.");
        }
        if (image == null || image.isEmpty()) {
            throw new AdRuleException("Hãy chọn ảnh banner (JPG, PNG hoặc WebP, tối đa 5 MB).");
        }
        AdBanner b = new AdBanner();
        b.setPartnerId(partner.getId());
        b.setPlacement(form.getPlacement());
        b.setTargetProvince(province(form.getTargetProvince()));
        b.setTitle(form.getTitle().trim());
        b.setTargetUrl(form.getTargetUrl().trim());
        b.setCpcCapPerCycle(form.getCpcCap());
        b.setImagePath(store(image));
        b.setStatus(AdEnums.BannerStatus.PENDING);
        b.setTermsAcceptedAt(now());
        return banners.save(b).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public BannerForm editForm(Long userId, Long bannerId) {
        AdBanner b = banner(userId, bannerId);
        BannerForm f = new BannerForm();
        f.setPlacement(b.getPlacement());
        f.setTargetProvince(b.getTargetProvince());
        f.setTitle(b.isHasPendingChange() && b.getPendingTitle() != null ? b.getPendingTitle() : b.getTitle());
        f.setTargetUrl(b.isHasPendingChange() && b.getPendingTargetUrl() != null ? b.getPendingTargetUrl() : b.getTargetUrl());
        f.setCpcCap(b.getCpcCapPerCycle());
        f.setAcceptTerms(true);
        return f;
    }

    @Override
    @Transactional(readOnly = true)
    public AdBanner banner(Long userId, Long bannerId) {
        Partner partner = requirePartner(userId);
        AdBanner b = banners.findById(bannerId).orElseThrow(() -> new NotFoundException("Banner " + bannerId));
        if (!b.getPartnerId().equals(partner.getId())) {
            throw new AccessDeniedException("Banner " + bannerId + " belongs to another partner");
        }
        return b;
    }

    @Override
    @Transactional
    public void edit(Long userId, Long bannerId, BannerForm form, MultipartFile image) {
        AdBanner b = banner(userId, bannerId);
        String title = form.getTitle().trim();
        String url = form.getTargetUrl().trim();
        boolean newImage = image != null && !image.isEmpty();
        switch (b.getStatus()) {
            case PENDING, REJECTED -> {
                if (b.getStatus() == AdEnums.BannerStatus.REJECTED && requirePartner(userId).getStatus() == AdEnums.PartnerStatus.BLOCKED) {
                    throw new AdRuleException("Bạn có bảng kê quá hạn nên chưa gửi lại được banner.");
                }
                b.setPlacement(form.getPlacement());
                b.setTargetProvince(province(form.getTargetProvince()));
                b.setTitle(title);
                b.setTargetUrl(url);
                b.setCpcCapPerCycle(form.getCpcCap());
                if (newImage) {
                    String old = b.getImagePath();
                    b.setImagePath(store(image));
                    files.delete(old);
                }
                b.setStatus(AdEnums.BannerStatus.PENDING);
                b.setRejectReason(null);
            }
            case RUNNING, PAUSED -> {
                if (b.getPlacement() != form.getPlacement() || !Objects.equals(b.getTargetProvince(), province(form.getTargetProvince()))) {
                    throw new AdRuleException("Banner đã chạy không đổi được vị trí hoặc tỉnh / thành; hãy hủy và gửi banner mới.");
                }
                b.setCpcCapPerCycle(form.getCpcCap());
                boolean contentChanged = newImage || !title.equals(b.getTitle()) || !url.equals(b.getTargetUrl());
                if (contentChanged) {
                    if (newImage) {
                        if (b.getPendingImagePath() != null) {
                            files.delete(b.getPendingImagePath());
                        }
                        b.setPendingImagePath(store(image));
                    }
                    b.setPendingTitle(title);
                    b.setPendingTargetUrl(url);
                    b.setHasPendingChange(true);
                }
            }
            default -> throw new AdRuleException("Banner đã hủy hoặc đã kết thúc nên không sửa được.");
        }
    }

    @Override
    @Transactional
    public void cancel(Long userId, Long bannerId) {
        AdBanner b = banner(userId, bannerId);
        LocalDateTime now = now();
        switch (b.getStatus()) {
            case PENDING, REJECTED -> {
            }
            case RUNNING, PAUSED -> statements.findFirstByBannerIdAndStatus(b.getId(), AdEnums.StatementStatus.OPEN)
                    .ifPresent(open -> open.close(now, b.getCpcPrice(), b.getCpcCapPerCycle()));
            default -> throw new AdRuleException("Banner này đã hủy hoặc đã kết thúc.");
        }
        b.setStatus(AdEnums.BannerStatus.CANCELLED);
        b.setEndedAt(now);
        b.setHasPendingChange(false);
        b.setPendingTitle(null);
        b.setPendingTargetUrl(null);
        b.setPendingImagePath(null);
    }

    @Override
    @Transactional(readOnly = true)
    public Resource image(Long userId, Long bannerId, boolean pendingVersion) {
        AdBanner b = banner(userId, bannerId);
        String path = pendingVersion ? b.getPendingImagePath() : b.getImagePath();
        if (path == null) {
            throw new NotFoundException("Banner image");
        }
        try {
            return files.load(path);
        } catch (FileStorageException e) {
            throw new NotFoundException("Banner image " + path);
        }
    }

    // ------------------------------------------------------------------ helpers

    private Partner requirePartner(Long userId) {
        return partners.findByUserId(userId)
                .orElseThrow(() -> new AdRuleException("Bạn cần đăng ký làm đối tác trước khi gửi banner (UC133)."));
    }

    /** Empty = nationwide; otherwise one of the provinces / cities of the place database. */
    private String province(String value) {
        String p = value == null ? "" : value.trim();
        if (p.isEmpty()) {
            return null;
        }
        if (!provinces().contains(p)) {
            throw new AdRuleException("Tỉnh / thành không có trong danh sách.");
        }
        return p;
    }

    private String store(MultipartFile image) {
        try {
            return files.store(image, FOLDER, FileRules.IMAGE_5MB).path();
        } catch (FileStorageException e) {
            throw new AdRuleException(e.getMessage() + " Ảnh banner phải là JPG, PNG hoặc WebP, tối đa 5 MB.");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
