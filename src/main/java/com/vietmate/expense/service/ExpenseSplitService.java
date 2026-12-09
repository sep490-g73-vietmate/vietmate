package com.vietmate.expense.service;

import com.vietmate.expense.dto.SplitDetail;
import com.vietmate.expense.dto.SplitHistory;

/**
 * Splitting the money round by round with closing the books (UC165 – UC167, SCR-58). Owner: Tỉnh.
 * <ul>
 *   <li><b>BR-42</b>: only the Trip Owner closes the books; a round needs at least one open expense; rounds are numbered
 *       1, 2, 3 … per trip. Closing copies the total, the number of expenses and the date range into
 *       {@code expense_splits}.</li>
 *   <li><b>BR-43</b>: an expense of a closed round can no longer be edited or deleted (MSG106); new expenses always go
 *       to the open round. Balances and the debts to settle still add up every round, so a debt that was not paid
 *       carries over to the next round.</li>
 * </ul>
 * Every ACTIVE member sees the history (UC166) and the detail of a round (UC167).
 */
public interface ExpenseSplitService {

    /** UC165: closes the open round; the members are told. @return the new round's number */
    int close(Long tripId, Long userId, String note);

    /** UC166 */
    SplitHistory history(Long tripId, Long userId);

    /** UC167 */
    SplitDetail detail(Long tripId, Long splitId, Long userId);
}
