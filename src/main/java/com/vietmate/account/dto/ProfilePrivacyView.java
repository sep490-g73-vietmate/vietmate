package com.vietmate.account.dto;

import com.vietmate.account.repository.ProfileFactsQuery.PastTrip;

import java.time.LocalDate;
import java.util.List;

/**
 * What the viewer may see on someone's profile (UC019, task 2.5).
 *
 * @param access      FULL = the details; RESTRICTED = only name and avatar (privacy setting); LOCKED = account locked
 * @param message     why the details are hidden, null for FULL
 * @param phone       null when hidden or not set
 * @param dateOfBirth null when hidden (then only {@code age} is shown) or not set
 * @param pastTrips   null when hidden
 */
public record ProfilePrivacyView(Access access, String message, String phone, LocalDate dateOfBirth, Integer age,
                                 List<PastTrip> pastTrips) {

    public enum Access { FULL, RESTRICTED, LOCKED }

    public boolean full() {
        return access == Access.FULL;
    }
}
