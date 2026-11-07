package com.vietmate.member.service;

/** A rule of the member module was broken; the message is shown to the user. */
public class MemberRuleException extends RuntimeException {

    public MemberRuleException(String message) {
        super(message);
    }
}
