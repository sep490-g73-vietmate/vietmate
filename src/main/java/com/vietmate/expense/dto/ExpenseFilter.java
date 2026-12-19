package com.vietmate.expense.dto;

import com.vietmate.expense.entity.ExpenseCategory;

/**
 * Filters and page of the expense list (SCR-31 for big groups, up to 20 people): category, who paid, a member who
 * shares the expense, open or closed round, a word of the description, and the page (10 expenses a page).
 *
 * @param round {@code "open"}, {@code "closed"} or empty for both
 * @param page  1-based; out of range is clamped
 */
public record ExpenseFilter(ExpenseCategory category, Long payerId, Long memberId, String round, String q, int page) {

    public static final int PAGE_SIZE = 10;

    public static ExpenseFilter none() {
        return new ExpenseFilter(null, null, null, null, null, 1);
    }

    public boolean active() {
        return category != null || payerId != null || memberId != null
                || (round != null && !round.isBlank()) || (q != null && !q.isBlank());
    }

    public String query() {
        return q == null ? "" : q.trim();
    }
}
