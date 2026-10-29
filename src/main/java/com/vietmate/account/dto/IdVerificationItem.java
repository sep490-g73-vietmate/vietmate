package com.vietmate.account.dto;

import com.vietmate.account.entity.VerificationStatus;

import java.time.LocalDateTime;

/** One request on the ID Verification Requests screen (SCR-43, UC123 – UC125). */
public record IdVerificationItem(Long id, Long userId, String fullName, String username, String email,
                                 LocalDateTime submittedAt, VerificationStatus status, boolean hasPhotos,
                                 String rejectReason) {
}
