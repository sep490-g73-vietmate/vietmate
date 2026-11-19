package com.vietmate.advertising.service;

import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.Partner;

import java.util.Optional;

/** UC133 Register as Partner, UC134 Update Partner Profile (BR-26). */
public interface PartnerService {

    Optional<Partner> partnerOf(Long userId);

    /** BR-26: only a Traveler whose identity is verified may register. */
    boolean canRegister(Long userId);

    /** @throws AdRuleException MSG113 when the identity is not verified, or when the user is already a partner */
    Partner register(Long userId, PartnerForm form);

    /** Contact details only; the wallet and the status are not changed here. */
    void update(Long userId, PartnerForm form);

    PartnerForm form(Long userId);

    /** The partner of the user, or AdRuleException asking to register first. */
    Partner require(Long userId);
}
