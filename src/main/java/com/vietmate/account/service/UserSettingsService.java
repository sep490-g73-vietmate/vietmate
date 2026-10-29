package com.vietmate.account.service;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.UserSettings;

/**
 * Privacy (UC014) and notification (UC015) settings, table user_settings (task 2.12).
 * Every account has one row (DR-51); a missing row is created with the defaults the first time it is needed.
 */
public interface UserSettingsService {

    /** The settings of a user, created with the defaults when missing. */
    UserSettings settingsOf(Long userId);

    PrivacySettingsForm privacyForm(Long userId);

    NotificationSettingsForm notificationForm(Long userId);

    void updatePrivacy(Long userId, PrivacySettingsForm form);

    void updateNotifications(Long userId, NotificationSettingsForm form);
}
