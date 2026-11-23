package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.entity.AdCampaign;
import com.vietmate.advertising.entity.AdClick;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdEnums.InvalidReason;
import com.vietmate.advertising.entity.AdImpression;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdBannerRepository;
import com.vietmate.advertising.repository.AdCampaignRepository;
import com.vietmate.advertising.repository.AdClickRepository;
import com.vietmate.advertising.repository.AdImpressionRepository;
import com.vietmate.advertising.repository.AdStatsQuery;
import com.vietmate.advertising.service.AdClock;
import com.vietmate.advertising.service.AdDisplayService;
import com.vietmate.advertising.service.AdEligibility;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.place.service.PlaceStatsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class AdDisplayServiceImpl implements AdDisplayService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Pattern BOT = Pattern.compile("bot|crawl|spider|slurp|curl|wget|python-requests|headless|httpclient|java/",
            Pattern.CASE_INSENSITIVE);

    private final AdSelector selector;
    private final AdBannerRepository banners;
    private final AdCampaignRepository campaigns;
    private final AdImpressionRepository impressions;
    private final AdClickRepository clicks;
    private final AdStatsQuery stats;
    private final WalletLedger ledger;
    private final FileStorageService files;
    private final PlaceStatsService places;
    private final AdClock clock;
    private final byte[] secret;

    public AdDisplayServiceImpl(AdSelector selector, AdBannerRepository banners, AdCampaignRepository campaigns,
                                AdImpressionRepository impressions, AdClickRepository clicks, AdStatsQuery stats,
                                WalletLedger ledger, FileStorageService files, PlaceStatsService places, AdClock clock,
                                @Value("${vietmate.ads.token-secret:}") String secret) {
        this.selector = selector;
        this.banners = banners;
        this.campaigns = campaigns;
        this.impressions = impressions;
        this.clicks = clicks;
        this.stats = stats;
        this.ledger = ledger;
        this.files = files;
        this.places = places;
        this.clock = clock;
        if (secret == null || secret.isBlank()) {
            // No key configured: a random one per start; tokens older than a restart become NO_IMPRESSION
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;
        } else {
            this.secret = secret.getBytes(StandardCharsets.UTF_8);
        }
    }

    @Override
    @Transactional
    public List<AdViews.ShownBanner> pick(AdEnums.Placement placement, String province, AdEnums.AdPage page, int count, Visitor visitor) {
        if (count <= 0) {
            return List.of();
        }
        LocalDateTime now = clock.now();
        AdSelector.Snapshot snap = selector.snapshot(placement, now.toLocalDate());
        String pageProvince = placement == AdEnums.Placement.HOME ? null : province;
        List<AdSelector.Candidate> candidates = placement == AdEnums.Placement.HOME ? snap.shown() : snap.forProvince(pageProvince);
        record Choice(AdSelector.Candidate candidate, AdBanner banner) {
        }
        Comparator<AdBanner> leastRecent = Comparator.comparing(AdBanner::getLastShownAt, Comparator.nullsFirst(Comparator.naturalOrder()));
        List<Choice> choices = new ArrayList<>();
        for (AdSelector.Candidate c : candidates) {
            c.banners().stream().min(leastRecent).ifPresent(b -> choices.add(new Choice(c, b)));
        }
        choices.sort((a, b) -> leastRecent.compare(a.banner(), b.banner()));
        String session = sha256(visitor.sessionId());
        List<AdViews.ShownBanner> shown = new ArrayList<>();
        for (Choice ch : choices.subList(0, Math.min(count, choices.size()))) {
            AdBanner b = ch.banner();
            AdCampaign c = ch.candidate().campaign();
            b.setLastShownAt(now);
            banners.save(b);
            AdImpression imp = impressions.save(new AdImpression(b.getId(), c.getId(), page, pageProvince, session, now));
            stats.addImpression(c.getId(), b.getId(), now.toLocalDate());
            shown.add(new AdViews.ShownBanner(b.getId(), b.getTitle(), "/ads/banners/" + b.getId() + "/image",
                    "/ads/click/" + token(imp.getId(), b.getId(), now), ch.candidate().partner().getBusinessName()));
        }
        return shown;
    }

    @Override
    @Transactional
    public Optional<ClickResult> click(String token, Visitor visitor) {
        Token t = Token.parse(token);
        if (t == null) {
            return Optional.empty();
        }
        Optional<AdBanner> found = banners.findById(t.bannerId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AdBanner banner = found.get();
        AdCampaign campaign = campaigns.findById(banner.getCampaignId()).orElseThrow();
        Partner partner = ledger.lock(campaign.getPartnerId()); // serialises the clicks of one wallet (BR-31)
        LocalDateTime now = clock.now();
        String session = sha256(visitor.sessionId());
        String ip = sha256(visitor.ip());

        Long impressionId = null;
        InvalidReason reason = null;
        if (validSignature(t) && !t.issuedAt().isBefore(now.minusMinutes(AdRules.TOKEN_MINUTES)) && !t.issuedAt().isAfter(now.plusMinutes(1))) {
            impressionId = impressions.findById(t.impressionId())
                    .filter(i -> i.getBannerId().equals(banner.getId()))
                    .map(AdImpression::getId).orElse(null);
        }
        BigDecimal price = selector.priceOn(campaign.getPlacement(), now.toLocalDate());
        if (impressionId == null) {
            reason = InvalidReason.NO_IMPRESSION;
        } else if (isBot(visitor.userAgent())) {
            reason = InvalidReason.BOT;
        } else if (visitor.userId() != null && visitor.userId().equals(partner.getUserId())) {
            reason = InvalidReason.OWN_CLICK;
        } else if (clicks.existsByCampaignIdAndSessionHashAndClickedAtAfter(campaign.getId(), session, now.minusMinutes(AdRules.DUPLICATE_MINUTES))) {
            reason = InvalidReason.DUPLICATE;
        } else if (clicks.countByIpHashAndClickedAtAfter(ip, now.minusHours(1)) >= AdRules.CLICKS_PER_HOUR_PER_ADDRESS) {
            reason = InvalidReason.SUSPICIOUS;
        } else if (banner.getStatus() != AdEnums.BannerStatus.APPROVED
                || AdEligibility.check(partner, campaign, price, true, now.toLocalDate()) != AdEligibility.State.RUNNING) {
            reason = InvalidReason.NOT_ELIGIBLE;
        }

        AdClick click = new AdClick(banner.getId(), campaign.getId(), impressionId, session, ip, now);
        if (reason == null) {
            click.markValid(price);
        } else {
            click.markInvalid(reason);
        }
        click = clicks.save(click);
        if (reason == null) {
            Long clickId = click.getId();
            ledger.post(partner, AdEnums.TransactionType.CLICK_CHARGE, price.negate(), now, tx -> tx.click(clickId));
            campaign.addSpend(price, now.toLocalDate());
            campaigns.save(campaign);
            stats.addClick(campaign.getId(), banner.getId(), now.toLocalDate(), 1, price);
        } else {
            stats.addClick(campaign.getId(), banner.getId(), now.toLocalDate(), 0, BigDecimal.ZERO);
        }
        return Optional.of(new ClickResult(banner.getTargetUrl(), reason == null, reason));
    }

    @Override
    @Transactional(readOnly = true)
    public Resource publicImage(Long bannerId) {
        AdBanner b = banners.findById(bannerId)
                .filter(x -> x.getStatus() == AdEnums.BannerStatus.APPROVED)
                .orElseThrow(() -> new NotFoundException("Banner " + bannerId));
        try {
            return files.load(b.getImagePath());
        } catch (FileStorageException e) {
            throw new NotFoundException("Banner image " + bannerId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> provinceOf(String destination) {
        return places.provinceOf(destination);
    }

    // ------------------------------------------------------------------ token: impression-banner-epochSeconds-signature

    record Token(long impressionId, long bannerId, LocalDateTime issuedAt, String payload, String signature) {

        static Token parse(String token) {
            if (token == null) {
                return null;
            }
            String[] p = token.split("-");
            if (p.length != 4) {
                return null;
            }
            try {
                long epoch = Long.parseLong(p[2]);
                return new Token(Long.parseLong(p[0]), Long.parseLong(p[1]),
                        LocalDateTime.ofEpochSecond(epoch, 0, ZONE.getRules().getOffset(java.time.Instant.ofEpochSecond(epoch))),
                        p[0] + "-" + p[1] + "-" + p[2], p[3]);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    String token(Long impressionId, Long bannerId, LocalDateTime at) {
        String payload = impressionId + "-" + bannerId + "-" + at.atZone(ZONE).toEpochSecond();
        return payload + "-" + sign(payload);
    }

    private boolean validSignature(Token t) {
        return MessageDigest.isEqual(sign(t.payload()).getBytes(StandardCharsets.US_ASCII), t.signature().getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean isBot(String userAgent) {
        return userAgent == null || userAgent.isBlank() || BOT.matcher(userAgent).find();
    }

    static String sha256(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
