package com.vietmate.member.dto;

import com.vietmate.member.entity.ReviewDecision;
import com.vietmate.member.entity.ReviewStatus;

import java.time.LocalDateTime;
import java.util.List;

/** SCR-45 Itinerary Group Review (UC059, UC060, UC103, GBR-22). */
public record ReviewPage(Long tripId, String tripTitle, boolean owner, int voters, Round round, List<Answer> answers,
                         ReviewDecision myDecision, String myReason) {

    /** The latest round, or null when the itinerary was never submitted. */
    public record Round(Long id, int version, ReviewStatus status, LocalDateTime submittedAt, LocalDateTime deadlineAt,
                        LocalDateTime closedAt, long approvals, long changeRequests) {
        public boolean open() { return status == ReviewStatus.OPEN; }
    }

    public record Answer(Long userId, String fullName, ReviewDecision decision, String reason, LocalDateTime at) {
    }

    public boolean canVote() { return !owner && round != null && round.open(); }

    public boolean canSubmit() { return owner && (round == null || round.status() != ReviewStatus.OPEN); }
}
