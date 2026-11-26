package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.Partner;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.util.Optional;

/** UC133 Register as Partner, UC134 Update Partner Profile (BR-26, BR-34). */
public interface PartnerService {

    Optional<Partner> partnerOf(Long userId);

    /** BR-26: only a Traveler whose identity is verified may register. */
    boolean canRegister(Long userId);

    /**
     * BR-34: the tax code and the business licence are required; the profile waits for the Admin (PENDING).
     *
     * @throws AdRuleException MSG113 when the identity is not verified, MSG115 when the tax code is used,
     *                         or when the user is already a partner or the licence file is missing / not allowed
     */
    Partner register(Long userId, PartnerForm form, MultipartFile licence);

    /**
     * Contact details and documents; the wallet and the lock status are not changed here.
     * A new tax code or licence, or saving a REJECTED profile, sends it back to the Admin (BR-34).
     *
     * @param licence new licence file, or null / empty to keep the current one
     * @return true when the profile went back to PENDING
     */
    boolean update(Long userId, PartnerForm form, MultipartFile licence);

    PartnerForm form(Long userId);

    /** The partner of the user, or AdRuleException asking to register first. */
    Partner require(Long userId);

    /** The partner's own business licence (BR-34). */
    Resource licence(Long userId);
}
