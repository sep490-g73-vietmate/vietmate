package com.vietmate.admin.service;

import com.vietmate.common.exception.BusinessException;

/** A rule of the admin features was broken; the message is shown to the user. */
public class AdminRuleException extends BusinessException {

    public AdminRuleException(String message) {
        super(message);
    }
}
