package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.PartnerService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class PartnerServiceImpl implements PartnerService {

    private final PartnerRepository partners;
    private final CurrentUserService users;

    public PartnerServiceImpl(PartnerRepository partners, CurrentUserService users) {
        this.partners = partners;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Partner> partnerOf(Long userId) {
        return partners.findByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canRegister(Long userId) {
        return users.brief(userId).verified();
    }

    @Override
    @Transactional
    public Partner register(Long userId, PartnerForm form) {
        if (!canRegister(userId)) {
            throw new AdRuleException(AdRules.MSG113);
        }
        if (partners.findByUserId(userId).isPresent()) {
            throw new AdRuleException("Tài khoản này đã có hồ sơ đối tác.");
        }
        Partner p = new Partner();
        p.setUserId(userId);
        copy(form, p);
        return partners.save(p);
    }

    @Override
    @Transactional
    public void update(Long userId, PartnerForm form) {
        Partner p = require(userId);
        copy(form, p);
    }

    @Override
    @Transactional(readOnly = true)
    public PartnerForm form(Long userId) {
        PartnerForm f = new PartnerForm();
        partners.findByUserId(userId).ifPresentOrElse(p -> {
            f.setBusinessName(p.getBusinessName());
            f.setBusinessType(p.getBusinessType());
            f.setTaxCode(p.getTaxCode());
            f.setAddress(p.getAddress());
            f.setPhoneNumber(p.getPhoneNumber());
            f.setContactEmail(p.getContactEmail());
        }, () -> {
            var u = users.brief(userId);
            f.setContactEmail(u.email());
        });
        return f;
    }

    @Override
    @Transactional(readOnly = true)
    public Partner require(Long userId) {
        return partners.findByUserId(userId)
                .orElseThrow(() -> new AdRuleException("Bạn cần đăng ký hồ sơ đối tác trước (UC133)."));
    }

    private static void copy(PartnerForm f, Partner p) {
        p.setBusinessName(f.getBusinessName().trim());
        p.setBusinessType(f.getBusinessType());
        p.setTaxCode(blankToNull(f.getTaxCode()));
        p.setAddress(blankToNull(f.getAddress()));
        p.setPhoneNumber(f.getPhoneNumber().trim());
        p.setContactEmail(f.getContactEmail().trim());
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
