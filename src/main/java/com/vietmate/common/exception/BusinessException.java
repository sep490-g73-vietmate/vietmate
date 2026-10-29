package com.vietmate.common.exception;

/**
 * A business rule (GBR-xx) was broken. The message is written for the user and is shown on the page as it is.
 * Modules may extend it (e.g. ExpenseRuleException) or throw it directly.
 */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }

    public BusinessException(String message, Throwable cause) {
        super(message, cause);
    }
}
