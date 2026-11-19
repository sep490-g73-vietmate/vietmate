package com.vietmate.member.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The open new-owner vote as the members page shows it (UC066, BR-11).
 *
 * @param waitingForTiePick the vote time is over with a tie; the former owner picks among {@code tied}
 * @param myChoice          user id the viewer voted for, or null
 * @param canVote           the viewer is an ACTIVE member other than the former owner and the vote is still running
 * @param isOldOwner        the viewer is the owner who wants to leave (can cancel, picks on a tie)
 */
public record ElectionView(Long id, String oldOwnerName, LocalDateTime deadlineAt, LocalDateTime tieDeadlineAt,
                           boolean waitingForTiePick, List<Candidate> candidates, List<Long> tied, Long myChoice,
                           int votes, int voters, boolean canVote, boolean isOldOwner) {

    public record Candidate(Long userId, String fullName, String username, long votes) {
    }
}
