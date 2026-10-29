package com.vietmate.account.service;

/** A broken ID verification rule; the message is shown to the user (MSG37, MSG38). */
public class VerificationRuleException extends RuntimeException {

    public VerificationRuleException(String message) {
        super(message);
    }
}
