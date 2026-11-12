package com.vietmate.groupplan.service;

import com.vietmate.common.exception.BusinessException;

/** A rule of the group polls was broken (DR-32, DR-33, GBR-02); the message is shown to the user. */
public class PollRuleException extends BusinessException {

    public PollRuleException(String message) {
        super(message);
    }
}
