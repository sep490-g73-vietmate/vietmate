package com.vietmate.advertising.service.impl;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.repository.PartnerRepository;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.PartnerService;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.Optional;

@Service
public class PartnerServiceImpl implements PartnerService {

    static final String LICENCE_REQUIRED = "Hãy tải lên giấy phép kinh doanh (ảnh JPG, PNG hoặc file PDF, tối đa 5 MB).";

    private final PartnerRepository partners;
    private final CurrentUserService users;
    private final FileStorageService files;

    public PartnerServiceImpl(PartnerRepository partners, CurrentUserService users, FileStorageService files) {
        this.partners = partners;
        this.users = users;
        this.files = files;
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
    public Partner register(Long userId, PartnerForm form, MultipartFile licence) {
        if (!canRegister(userId)) {
            throw new AdRuleException(AdRules.MSG113);
        }
        if (partners.findByUserId(userId).isPresent()) {
            throw new AdRuleException("Tài khoản này đã có hồ sơ đối tác.");
        }
        String taxCode = taxCode(form);
        checkTaxCodeFree(taxCode, null);
        if (isEmpty(licence)) {
            throw new AdRuleException(LICENCE_REQUIRED);
        }
        Partner p = new Partner();
        p.setUserId(userId);
        copy(form, p);
        p.setTaxCode(taxCode);
        p.setLicencePath(store(licence));
        return partners.save(p);
    }

    @Override
    @Transactional
    public boolean update(Long userId, PartnerForm form, MultipartFile licence) {
        Partner p = require(userId);
        String taxCode = taxCode(form);
        checkTaxCodeFree(taxCode, p.getId());
        boolean documentsChanged = !taxCode.equals(p.getTaxCode()) || !isEmpty(licence);
        boolean wasRejected = p.getVerificationStatus() == AdEnums.PartnerVerification.REJECTED;
        copy(form, p);
        p.setTaxCode(taxCode);
        if (!isEmpty(licence)) {
            String old = p.getLicencePath();
            p.setLicencePath(store(licence));
            if (old != null) {
                files.delete(old);
            }
        }
        if (documentsChanged || wasRejected) {
            p.resubmit();
            return true;
        }
        return false;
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

    @Override
    @Transactional(readOnly = true)
    public Resource licence(Long userId) {
        return files.load(require(userId).getLicencePath());
    }

    private void checkTaxCodeFree(String taxCode, Long ownId) {
        partners.findByTaxCode(taxCode).ifPresent(other -> {
            if (!other.getId().equals(ownId)) {
                throw new AdRuleException(AdRules.MSG115);
            }
        });
    }

    private String store(MultipartFile licence) {
        try {
            return files.store(licence, AdRules.LICENCE_FOLDER, AdRules.LICENCE).path();
        } catch (FileStorageException e) {
            throw new AdRuleException(LICENCE_REQUIRED);
        }
    }

    private static String taxCode(PartnerForm form) {
        String t = form.getTaxCode() == null ? "" : form.getTaxCode().trim();
        if (!t.matches(AdRules.TAX_CODE_PATTERN)) {
            throw new AdRuleException(AdRules.MSG114);
        }
        return t;
    }

    private static boolean isEmpty(MultipartFile f) {
        return f == null || f.isEmpty();
    }

    private static void copy(PartnerForm f, Partner p) {
        p.setBusinessName(f.getBusinessName().trim());
        p.setBusinessType(f.getBusinessType());
        p.setAddress(blankToNull(f.getAddress()));
        p.setPhoneNumber(f.getPhoneNumber().trim());
        p.setContactEmail(f.getContactEmail().trim());
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
