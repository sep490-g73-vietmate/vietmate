package com.vietmate.groupplan.dto;

import com.vietmate.groupplan.entity.SuggestionStatus;

import java.time.LocalDateTime;

public record SuggestionItemViewDto(
        Long id,
        String activityName,
        String description,
        String placeId,
        SuggestionStatus status,
        String statusCode,
        String statusLabel,
        Long suggestedById,
        String suggesterName,
        String suggesterAvatarUrl,
        String suggesterInitials,
        String suggesterRoleLabel,
        LocalDateTime createdAt,
        String createdAtLabel,
        LocalDateTime respondedAt,
        String respondedAtLabel,
        Long acceptedActivityId,
        String acceptedDayLabel
) {
    public boolean isPending() {
        return status == SuggestionStatus.PENDING;
    }

    public boolean isAccepted() {
        return status == SuggestionStatus.ACCEPTED;
    }

    public boolean isRejected() {
        return status == SuggestionStatus.REJECTED;
    }
}

