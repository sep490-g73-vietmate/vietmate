package com.vietmate.account.service;

import com.vietmate.account.entity.User;

/** Tells the user the result of the ID review (UC124, UC125): by email now, in-app once the notification service exists. */
public interface IdVerificationNotifier {

    void approved(User user);

    void rejected(User user, String reason);
}
