package com.vietmate.account.dto;

import com.vietmate.account.repository.ProfileFactsQuery.PastTrip;

import java.time.LocalDate;
import java.util.List;

/**
 * What the viewer may see on someone's profile (UC019, task 2.5).
 *
 * @param access      FULL = the details; RESTRICTED = only name and avatar (privacy setting); UNAVAILABLE = the account
 *                    is LOCKED, DEACTIVATED or does not exist: nothing about it is shown, only MSG27 (UC019, DR-54)
 * @param message     why the details are hidden, null for FULL
 * @param phone       null when hidden or not set
 * @param dateOfBirth null when hidden (then only {@code age} is shown) or not set
 * @param pastTrips   null when hidden
 */
public record ProfilePrivacyView(Access access, String message, String phone, LocalDate dateOfBirth, Integer age,
                                 List<PastTrip> pastTrips) {

    public enum Access { FULL, RESTRICTED, UNAVAILABLE }

    /** MSG27 (R3 V.2): shown for a LOCKED, DEACTIVATED or unknown account; the same page for all three. */
    public static final String MSG27_UNAVAILABLE = "Hồ sơ này không khả dụng.";

    public static ProfilePrivacyView unavailable() {
        return new ProfilePrivacyView(Access.UNAVAILABLE, MSG27_UNAVAILABLE, null, null, null, null);
    }

    public boolean available() {
        return access != Access.UNAVAILABLE;
    }

    public boolean full() {
        return access == Access.FULL;
    }
}
