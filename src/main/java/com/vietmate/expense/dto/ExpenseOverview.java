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
 * @param canManage  the viewer is the Trip Owner of a trip that is not COMPLETED and may add, edit and delete
 *                   expenses (GBR-02, DR-24)
 * @param members    ACTIVE members, offered as payer and participants in the form
 * @param myBalance  the viewer's balance: positive = gets back, negative = owes
 * @param settled    every balance is 0
 * @param expenses   the expenses of the current page only (10 a page, after the filters); totals cover every expense
 * @param expenseCount every expense of the trip
 * @param openTotal  sum of the expenses of the open round, not closed yet (UC165)
 * @param roundCount number of closed rounds
 */
public record ExpenseOverview(Long tripId, String tripTitle, Long viewerId, boolean canManage,
                              long total, Map<ExpenseCategory, Long> byCategory,
                              List<Row> expenses, List<Balance> balances, List<Suggestion> suggestions,
                              List<Payment> payments, List<Person> members, long myBalance, boolean settled,
                              int expenseCount, long openTotal, int openCount, int roundCount, Paging paging) {

    /** The page of the filtered list: {@code matched} expenses for {@code matchedTotal} đồng. */
    public record Paging(ExpenseFilter filter, int page, int totalPages, int matched, long matchedTotal) {
        public boolean hasPrev() {
            return page > 1;
        }

        public boolean hasNext() {
            return page < totalPages;
        }
    }

    /** @param locked recorded before a confirmed payment: cannot be edited or deleted (GBR-23) */
    public record Row(Long id, String description, long amount, ExpenseCategory category, SplitType splitType,
                      LocalDate date, Long payerId, String payerName, List<Part> parts, boolean locked) {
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
