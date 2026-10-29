package com.vietmate.discovery.service;

import com.vietmate.common.exception.BusinessException;

/** A discovery rule was broken (GBR-03, GBR-21 …); the message is shown to the user. */
public class DiscoveryRuleException extends BusinessException {

    public DiscoveryRuleException(String message) {
        super(message);
    }
}
