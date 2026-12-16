package com.vietmate.expense.service;

import java.math.BigDecimal;

/**
 * Settling the debts of a trip (SCR-31: UC099 mark as sent, UC100 confirm received; GBR-23, DR-49).
 * A settlement is PENDING until the creditor confirms it; only CONFIRMED settlements change the balances.
 * Wrong person: {@link org.springframework.security.access.AccessDeniedException} (MSG07, 403); otherwise
 * {@link ExpenseRuleException} with the message for the user.
 */
public interface SettlementService {

    /**
     * UC099: the debtor says they sent {@code amount} to {@code creditorId}. The debtor must still owe money, the amount
     * must be above 0 and not more than what is still owed, and the two people must not have a PENDING settlement
     * already (DR-49); otherwise MSG92. The creditor is told.
     *
     * @return the creditor's name, for MSG104
     */
    String markSent(Long tripId, Long debtorId, Long creditorId, BigDecimal amount);

    /**
     * UC100: the creditor confirms a PENDING settlement: CONFIRMED with confirmed_at, balances change, earlier expenses
     * are locked, the debtor is told.
     *
     * @return true when nobody owes anything any more (MSG103), otherwise MSG105
     */
    boolean confirmReceived(Long tripId, Long settlementId, Long creditorId);

    /** UC100 alternative flow: the creditor has not received the money; the PENDING settlement is deleted and the debtor told. */
    void notReceived(Long tripId, Long settlementId, Long creditorId);

    /**
     * DEF-64: the user still owes money, is still owed money or has a PENDING settlement in this trip. A member who left
     * or was removed keeps the expense page of the trip while this is true.
     */
    boolean hasOpenBalance(Long tripId, Long userId);
}
