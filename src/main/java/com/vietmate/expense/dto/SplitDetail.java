package com.vietmate.expense.dto;

import java.util.List;

/**
 * One closed round (UC167): who paid and carried what in this round only, the transfers that would settle the round
 * on its own, and its expenses. The book balance on SCR-31 still adds every round together (BR-43).
 */
public record SplitDetail(Long tripId, String tripTitle, SplitHistory.Round round, List<Member> members,
                          List<ExpenseOverview.Suggestion> transfers, List<ExpenseOverview.Row> expenses) {

    /** @param net paid - owed in this round: positive = gets back, negative = owes */
    public record Member(Long userId, String name, long paid, long owed, long net) {
    }
}
