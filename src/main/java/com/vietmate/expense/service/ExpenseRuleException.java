package com.vietmate.expense.service;

import com.vietmate.common.exception.BusinessException;

/** A rule of the expense book was broken (GBR-02, GBR-23); the message is shown to the user. */
public class ExpenseRuleException extends BusinessException {

    public ExpenseRuleException(String message) {
        super(message);
    }
}
