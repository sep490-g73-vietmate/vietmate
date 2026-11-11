package com.vietmate.member.dto;

import com.vietmate.member.entity.TripRole;

import java.time.LocalDateTime;

/** One row of the Trip Members screen (UC063, SCR-17). */
public record MemberView(Long userId, String fullName, String username, String avatarUrl, TripRole role,
                         LocalDateTime joinedAt, Double rating) {

    public String initial() {
        return fullName == null || fullName.isBlank() ? "?" : fullName.substring(0, 1).toUpperCase();
    }
}
