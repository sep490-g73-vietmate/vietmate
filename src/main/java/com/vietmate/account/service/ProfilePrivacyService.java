package com.vietmate.account.service;

import com.vietmate.account.dto.ProfilePrivacyView;

/**
 * Applies the privacy settings (UC014) when someone opens a profile (UC019, task 2.5).
 * <ul>
 *   <li>The user and the Admin always see everything.</li>
 *   <li>A LOCKED, DEACTIVATED or unknown account is UNAVAILABLE: the page shows only MSG27, never the name or
 *       avatar, and the three cases look the same (DR-54).</li>
 *   <li>PUBLIC: everybody, guests too; TRIP_MEMBERS: people who share a trip with the user; PRIVATE: nobody else.</li>
 *   <li>Phone number, date of birth and past trips are shown only when their switch is on.</li>
 * </ul>
 */
public interface ProfilePrivacyService {

    /**
     * @param viewerId null for a guest
     * @return {@link ProfilePrivacyView.Access#UNAVAILABLE} when the user does not exist, or is LOCKED or DEACTIVATED
     *         and the viewer is not the user or an Admin
     */
    ProfilePrivacyView view(Long profileUserId, Long viewerId, boolean viewerIsAdmin);
}
