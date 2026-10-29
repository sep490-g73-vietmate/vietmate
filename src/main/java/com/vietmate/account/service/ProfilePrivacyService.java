package com.vietmate.account.service;

import com.vietmate.account.dto.ProfilePrivacyView;

/**
 * Applies the privacy settings (UC014) when someone opens a profile (UC019, task 2.5).
 * <ul>
 *   <li>The user and the Admin always see everything.</li>
 *   <li>A DEACTIVATED account is hidden (rule 16): the profile is answered with 404.</li>
 *   <li>A LOCKED account shows only that it is locked.</li>
 *   <li>PUBLIC: everybody, guests too; TRIP_MEMBERS: people who share a trip with the user; PRIVATE: nobody else.</li>
 *   <li>Phone number, date of birth and past trips are shown only when their switch is on.</li>
 * </ul>
 */
public interface ProfilePrivacyService {

    /**
     * @param viewerId null for a guest
     * @throws com.vietmate.common.exception.NotFoundException when the user does not exist or is DEACTIVATED
     */
    ProfilePrivacyView view(Long profileUserId, Long viewerId, boolean viewerIsAdmin);
}
