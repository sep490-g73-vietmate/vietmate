package com.vietmate.groupplan.dto;

import com.vietmate.groupplan.entity.PollStatus;

import java.time.LocalDateTime;
import java.util.List;

/** What SCR-28 (tab Bình chọn) shows: the polls of a trip with their results (UC071). */
public final class PollViews {

    private PollViews() {
    }

    public record Page(Long tripId, String tripTitle, Long viewerId, List<Item> polls) {

        public long openCount() {
            return polls.stream().filter(p -> p.status() == PollStatus.OPEN).count();
        }
    }

    /**
     * @param canManage the viewer created the poll or is the Trip Owner: may close and delete (GBR-02)
     * @param canEdit   canManage, the poll is OPEN and nobody has voted yet (UC073)
     */
    public record Item(Long id, String question, PollStatus status, Long creatorId, String creatorName,
                       LocalDateTime createdAt, LocalDateTime closedAt, long totalVotes, Long myOptionId,
                       boolean canManage, boolean canEdit, List<Choice> options) {

        public boolean open() {
            return status == PollStatus.OPEN;
        }
    }

    /** One choice with its votes and share of all votes in percent (rounded). */
    public record Choice(Long id, String text, long votes, int percent, boolean mine, boolean leading) {
    }
}
