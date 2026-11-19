package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdPrice;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.AdPriceRepository;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** UC133 – UC135 (W11-4.1). Validation of the fields is on {@link PartnerForm}; the values are trimmed here. */
@Service
public class PartnerProfileServiceImpl implements PartnerProfileService {

    private static final Logger log = LoggerFactory.getLogger(PartnerProfileServiceImpl.class);

    public static final String ALREADY_PARTNER = "Bạn đã có hồ sơ đối tác.";
    public static final String BAD_PHONE = "Số điện thoại không hợp lệ.";
    public static final String NOT_PARTNER = "Bạn chưa đăng ký làm đối tác. Hãy đăng ký hồ sơ đối tác trước.";

    private final PartnerRepository partners;
    private final AdPriceRepository prices;
    private final Clock clock;

    public PartnerProfileServiceImpl(PartnerRepository partners, AdPriceRepository prices, Optional<Clock> clock) {
        this.partners = partners;
        this.prices = prices;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Partner> profile(Long userId) {
        return userId == null ? Optional.empty() : partners.findByUserId(userId);
    }

    @Override
    @Transactional
    public Long register(Long userId, PartnerForm form) {
        if (partners.findByUserId(userId).isPresent()) {
            throw new AdRuleException(ALREADY_PARTNER);
        }
        Partner p = new Partner();
        p.setUserId(userId);
        p.setStatus(AdEnums.PartnerStatus.ACTIVE);
        copy(form, p);
        try {
            Long id = partners.saveAndFlush(p).getId();
            log.info("User {} registered as partner {} (UC133)", userId, id);
            return id;
        } catch (DataIntegrityViolationException e) {
            throw new AdRuleException(ALREADY_PARTNER);   // two tabs at once: uk_partners_user
        }
    }

    @Override
    @Transactional
    public void update(Long userId, PartnerForm form) {
        Partner p = partners.findByUserId(userId).orElseThrow(() -> new AdRuleException(NOT_PARTNER));
        copy(form, p);
        partners.save(p);
    }

    @Override
    @Transactional(readOnly = true)
    public Prices prices(Long userId) {
        if (partners.findByUserId(userId).isEmpty()) {
            throw new AdRuleException(NOT_PARTNER);
        }
        LocalDate today = LocalDate.now(clock);
        Map<AdEnums.Placement, AdPrice> current = new EnumMap<>(AdEnums.Placement.class);
        List<AdPrice> upcoming = new ArrayList<>();
        List<AdPrice> history = new ArrayList<>();
        // newest first: the first row of a side already in force is its current price
        for (AdPrice p : prices.findAllByOrderByEffectiveFromDescPlacementAsc()) {
            if (p.getEffectiveFrom().isAfter(today)) {
                upcoming.add(p);
            } else if (!current.containsKey(p.getPlacement())) {
                current.put(p.getPlacement(), p);
            } else {
                history.add(p);
            }
        }
        upcoming.sort(Comparator.comparing(AdPrice::getEffectiveFrom).thenComparing(AdPrice::getPlacement));
        return new Prices(today, List.copyOf(current.values()), upcoming, history);
    }

    /** Checks the phone first, so a refused form changes nothing. */
    private static void copy(PartnerForm f, Partner p) {
        String phone = f.getPhoneNumber().replaceAll("[\\s.]", "");
        if (!phone.matches("(\\+84|0)\\d{9}")) {
            throw new AdRuleException(BAD_PHONE);
        }
        p.setBusinessName(f.getBusinessName().trim());
        p.setBusinessType(f.getBusinessType());
        p.setAddress(f.getAddress() == null || f.getAddress().isBlank() ? null : f.getAddress().trim());
        p.setPhoneNumber(phone);
        p.setContactEmail(f.getContactEmail().trim().toLowerCase(Locale.ROOT));
    }
}
