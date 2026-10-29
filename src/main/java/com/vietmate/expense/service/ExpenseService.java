package com.vietmate.expense.service;

import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.dto.ExpenseOverview;

import java.math.BigDecimal;

/**
 * Shared expenses of a trip (FE-06, SCR-31).
 * <ul>
 *   <li>Every ACTIVE member sees the book; only the Trip Owner adds, edits and deletes expenses (GBR-02).</li>
 *   <li>A member who owes money records a payment; it counts only after the payee confirms it (GBR-23).</li>
 *   <li>An expense recorded before a confirmed payment can no longer be edited or deleted (GBR-23).</li>
 *   <li>A member who left keeps their balance until it is settled.</li>
 *   <li>The expenses of a COMPLETED trip cannot be changed; its debts can still be settled (DR-24).</li>
 *   <li>EQUAL split: the đồng that cannot be divided go to the payer (DR-23).</li>
 * </ul>
 * Every method throws {@link org.springframework.security.access.AccessDeniedException} for a user without the
 * right, and {@link ExpenseRuleException} when a rule is broken.
 */
public interface ExpenseService {

    ExpenseOverview overview(Long tripId, Long userId);

    Long add(Long tripId, Long userId, ExpenseForm form);

    ExpenseForm editForm(Long tripId, Long expenseId, Long userId);

    void update(Long tripId, Long expenseId, Long userId, ExpenseForm form);

    void delete(Long tripId, Long expenseId, Long userId);

    /** The signed-in member says they paid {@code payeeId}; PENDING until the payee confirms. */
    Long recordPayment(Long tripId, Long userId, Long payeeId, BigDecimal amount);

    /** The signed-in member says they received money from {@code payerId} (e.g. cash); CONFIRMED at once. */
    Long recordReceived(Long tripId, Long userId, Long payerId, BigDecimal amount);

    /** The payee confirms a PENDING payment. */
    void confirmPayment(Long tripId, Long paymentId, Long userId);

    /** The payer or the payee withdraws a PENDING payment. */
    void cancelPayment(Long tripId, Long paymentId, Long userId);
}
