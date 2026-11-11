package com.vietmate.groupplan.service;

import com.vietmate.common.exception.BusinessException;

/** A rule of the group notes or the checklist was broken (GBR-02, DR-34, DR-50); the message is shown to the user. */
public class GroupPlanRuleException extends BusinessException {

    public GroupPlanRuleException(String message) {
        super(message);
    }
}
