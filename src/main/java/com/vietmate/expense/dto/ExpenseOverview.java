package com.vietmate.expense.dto;

import com.vietmate.expense.entity.ExpenseCategory;
import com.vietmate.expense.entity.PaymentStatus;
import com.vietmate.expense.entity.SplitType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Everything the expense page shows (SCR-31); built inside the transaction because open-in-view is off.
 *
 * @param owner      the viewer is the Trip Owner
 * @param canManage  the viewer is the Trip Owner and the book is not locked (DR-24): may edit every open expense and close the round
 * @param canAdd     the book is not locked: every ACTIVE member may record an expense (UC114)
 * @param finalCloseUntil for a COMPLETED trip whose book is still open: last day of the final round, else null
 * @param bookLocked the trip is COMPLETED and its final round is over: nothing can be added, changed, reported or closed
 * @param members    ACTIVE members, offered as payer and participants in the form
 * @param myBalance  the viewer's balance: positive = gets back, negative = owes
 * @param settled    every balance is 0
 * @param expenses   the expenses of the current page only (10 a page, after the filters); totals cover every expense
 * @param expenseCount every expense of the trip
 * @param openTotal  sum of the expenses of the open round, not closed yet (UC165)
 * @param roundCount number of closed rounds
 * @param leftTrip   the viewer left or was removed from the trip but still owes, is owed or has a PENDING transfer (DEF-64):
 *                   the page shows only what the viewer has to pay or confirm
 */
public record ExpenseOverview(Long tripId, String tripTitle, Long viewerId, boolean owner, boolean canManage, boolean canAdd, LocalDate finalCloseUntil, boolean bookLocked,
                              long total, Map<ExpenseCategory, Long> byCategory,
                              List<Row> expenses, List<Balance> balances, List<Suggestion> suggestions,
                              List<Payment> payments, List<Person> members, long myBalance, boolean settled,
                              int expenseCount, long openTotal, int openCount, int roundCount, Paging paging,
                              boolean leftTrip) {

    /** The page of the filtered list: {@code matched} expenses for {@code matchedTotal} đồng. */
    public record Paging(ExpenseFilter filter, int page, int totalPages, int matched, long matchedTotal) {
        public boolean hasPrev() {
            return page > 1;
        }

        public boolean hasNext() {
            return page < totalPages;
        }
    }

    /**
     * @param locked      in a closed split round: cannot be edited or deleted (BR-43)
     * @param createdById the member who recorded the expense, or {@code null} for old rows
     * @param canEdit     the viewer recorded it or is the Trip Owner (GBR-02), and it is still open
     */
    public record Row(Long id, String description, long amount, ExpenseCategory category, SplitType splitType,
                      LocalDate date, Long payerId, String payerName, List<Part> parts, boolean locked,
                      Long createdById, String createdByName, boolean canEdit) {
    }

    public record Part(Long userId, String name, long amount) {
    }

    /** @param left the member left or was removed from the trip; their balance is kept until it is settled */
    public record Balance(Long userId, String name, long paid, long owed, long sent, long received, long balance, boolean left) {
    }

    public record Suggestion(Long fromId, String fromName, Long toId, String toName, long amount) {
    }

    public record Payment(Long id, Long payerId, String payerName, Long payeeId, String payeeName, long amount,
                          PaymentStatus status, LocalDateTime createdAt, LocalDateTime confirmedAt) {
    }

    public record Person(Long userId, String name) {
    }
}
