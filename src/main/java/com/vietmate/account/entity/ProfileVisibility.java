package com.vietmate.account.entity;

/** user_settings.profile_visibility (UC014, DR-51): who can see the profile. */
public enum ProfileVisibility {
    /** Everybody, guests included. */
    PUBLIC,
    /** Only people who travel (or travelled) in the same trip. */
    TRIP_MEMBERS,
    /** Only the user. */
    PRIVATE
}
