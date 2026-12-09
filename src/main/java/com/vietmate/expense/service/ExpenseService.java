package com.vietmate.expense.service;

import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.dto.ExpenseOverview;

import java.math.BigDecimal;

/**
 * Shared expenses of a trip (SCR-31: UC097 view, UC114 add, UC115 edit, UC116 delete). Settling debts (UC098 – UC100)
 * is {@link SettlementService}.
 * <ul>
 *   <li>Every ACTIVE member sees the book; only the Trip Owner adds, edits and deletes expenses (GBR-02).</li>
 *   <li>An expense recorded before a confirmed settlement can no longer be edited or deleted (GBR-23, MSG101).</li>
 *   <li>An expense of a closed round (UC165) can no longer be edited or deleted (BR-43, MSG106).</li>
 *   <li>A member who left keeps their balance until it is settled.</li>
 *   <li>The expenses of a COMPLETED trip cannot be changed (DR-24, MSG102); its debts can still be settled.</li>
 *   <li>CUSTOM split: the parts must add up to the amount (DR-22, MSG100).</li>
 *   <li>EQUAL split: the đồng that cannot be divided go to the payer (DR-23).</li>
 * </ul>
 * Every method throws {@link org.springframework.security.access.AccessDeniedException} for a user without the
 * right, and {@link ExpenseRuleException} when a rule is broken.
 */
public interface ExpenseService {

    default ExpenseOverview overview(Long tripId, Long userId) {
        return overview(tripId, userId, com.vietmate.expense.dto.ExpenseFilter.none());
    }

    /** UC097 with the filters and the page of the list (big groups, up to 20 people). */
    ExpenseOverview overview(Long tripId, Long userId, com.vietmate.expense.dto.ExpenseFilter filter);

    Long add(Long tripId, Long userId, ExpenseForm form);

    ExpenseForm editForm(Long tripId, Long expenseId, Long userId);

    void update(Long tripId, Long expenseId, Long userId, ExpenseForm form);

    void delete(Long tripId, Long expenseId, Long userId);
}
