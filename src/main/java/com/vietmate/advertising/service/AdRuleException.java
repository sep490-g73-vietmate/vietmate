package com.vietmate.advertising.service;

/** A rule of the advertising flow (BF-05) stopped the action; the message is shown to the user. */
public class AdRuleException extends RuntimeException {

    public AdRuleException(String message) {
        super(message);
    }
}
