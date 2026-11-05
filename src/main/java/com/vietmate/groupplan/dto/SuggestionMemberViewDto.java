package com.vietmate.groupplan.dto;

public record SuggestionMemberViewDto(
        Long userId,
        String fullName,
        String username,
        String avatarUrl,
        String initials,
        boolean owner,
        String roleLabel
) {
}

