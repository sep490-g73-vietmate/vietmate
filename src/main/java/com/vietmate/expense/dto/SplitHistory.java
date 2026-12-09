package com.vietmate.expense.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * SCR-58 Lịch sử chia tiền (UC167): the closed rounds of a trip, newest first, and the round that is still open.
 *
 * @param canClose the viewer is the Trip Owner and the open round has at least one expense (UC165, BR-42)
 */
public record SplitHistory(Long tripId, String tripTitle, boolean isOwner, boolean canClose,
                           long openTotal, int openCount, List<Round> rounds, long closedTotal) {

    /** One closed round, as stored when it was closed. */
    public record Round(Long id, int roundNo, String note, long total, int count, LocalDate fromDate, LocalDate toDate,
                        String closedByName, LocalDateTime closedAt) {
    }
}
