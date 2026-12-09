package com.vietmate.expense.service;

import com.vietmate.expense.dto.SplitDetail;
import com.vietmate.expense.dto.SplitHistory;

/**
 * Splitting the money round by round with closing the books (UC165 – UC167, SCR-31, SCR-58). Owner: Tỉnh.
 * <ul>
 *   <li><b>BR-42</b>: only the Trip Owner closes the books; a round needs at least one open expense; rounds are numbered
 *       1, 2, 3 … per trip. Closing copies the total, the number of expenses and the date range into
 *       {@code expense_splits} (DR-59).</li>
 *   <li><b>BR-43</b>: an expense of a closed round can no longer be edited or deleted (MSG101); new expenses always go
 *       to the open round. A wrong expense is reported to the Trip Owner before closing (UC166).</li>
 *   <li><b>BR-23</b>: balances and suggested transfers are calculated over all expenses and confirmed payments, so a
 *       debt not paid in one round is carried over to the next round.</li>
 * </ul>
 */
public interface ExpenseSplitService {

    /** UC165: closes the open round (MSG128 when nothing is open, MSG102 for a COMPLETED trip, MSG92 on a clash). */
    int close(Long tripId, Long userId, String note);

    /** UC166: an ACTIVE member tells the Trip Owner that an open expense is wrong (MSG02, MSG03, MSG101, MSG129). */
    void reportWrong(Long tripId, Long expenseId, Long userId, String reason);

    /** UC167: the closed rounds of the trip, newest first. */
    SplitHistory history(Long tripId, Long userId);

    /** UC167: one closed round with its expenses, shares and suggested transfers. */
    SplitDetail detail(Long tripId, Long splitId, Long userId);
}
