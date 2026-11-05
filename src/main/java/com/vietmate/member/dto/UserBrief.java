package com.vietmate.member.dto;

/** The account facts the trip modules show or check. */
public record UserBrief(Long id, String username, String fullName, String email, String avatarUrl, boolean verified) {
}
