package com.vietmate.member.dto;

import java.time.LocalDateTime;

/** A pending member suggestion on the Members screen (UC064, GBR-18). */
public record SuggestionView(Long id, Long userId, String fullName, String username, String suggestedByName,
                             String message, LocalDateTime createdAt) {
}
