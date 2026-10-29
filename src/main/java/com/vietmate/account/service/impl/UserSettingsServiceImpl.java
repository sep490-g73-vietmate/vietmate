package com.vietmate.account.service.impl;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.UserSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional
public class UserSettingsServiceImpl implements UserSettingsService {

    private final UserSettingsRepository userSettingsRepository;
    private final UserRepository userRepository;

    public UserSettingsServiceImpl(UserSettingsRepository userSettingsRepository,
                                   UserRepository userRepository) {
        this.userSettingsRepository = userSettingsRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public PrivacySettingsForm getPrivacySettings(String email) {
        UserSettings settings = getOrCreateSettings(email);
        return PrivacySettingsForm.fromEntity(settings);
    }

    @Override
    @Transactional
    public void updatePrivacySettings(String email, PrivacySettingsForm form) {
        UserSettings settings = getOrCreateSettings(email);
        if (form != null) {
            form.applyToEntity(settings);
            userSettingsRepository.save(settings);
        }
    }

    @Override
    @Transactional
    public NotificationSettingsForm getNotificationSettings(String email) {
        UserSettings settings = getOrCreateSettings(email);
        return NotificationSettingsForm.fromEntity(settings);
    }

    @Override
    @Transactional
    public void updateNotificationSettings(String email, NotificationSettingsForm form) {
        UserSettings settings = getOrCreateSettings(email);
        if (form != null) {
            form.applyToEntity(settings);
            userSettingsRepository.save(settings);
        }
    }

    @Override
    @Transactional
    public UserSettings getOrCreateSettings(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));
        return getOrCreateSettingsForUser(user);
    }

    @Override
    @Transactional
    public UserSettings getOrCreateSettings(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID không được để trống");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId));
        return getOrCreateSettingsForUser(user);
    }

    private UserSettings getOrCreateSettingsForUser(User user) {
        return userSettingsRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    UserSettings defaultSettings = new UserSettings(user);
                    defaultSettings.setProfileVisibility(ProfileVisibility.PUBLIC);
                    defaultSettings.setShowPhoneNumber(false);
                    defaultSettings.setShowDateOfBirth(false);
                    defaultSettings.setShowPastTrips(true);
                    defaultSettings.setInvitePermission(InvitePermission.EVERYONE);
                    defaultSettings.setNotifyInApp(true);
                    defaultSettings.setNotifyEmail(true);
                    defaultSettings.setNotifyTrip(true);
                    defaultSettings.setNotifyInvitation(true);
                    defaultSettings.setNotifyJoinRequest(true);
                    defaultSettings.setNotifyReview(true);
                    defaultSettings.setNotifyMessage(true);
                    defaultSettings.setNotifyExpense(true);
                    return userSettingsRepository.save(defaultSettings);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public boolean allows(Long userId, NotificationCategory category, NotificationChannel channel) {
        if (userId == null || category == null || channel == null) {
            return false;
        }

        Optional<UserSettings> settingsOpt = userSettingsRepository.findByUserId(userId);
        UserSettings settings;
        if (settingsOpt.isEmpty()) {
            // Check if user exists to initialize default settings
            Optional<User> userOpt = userRepository.findById(userId);
            if (userOpt.isEmpty()) {
                return false;
            }
            // User exists but has no settings record: defaults are all true
            return true;
        } else {
            settings = settingsOpt.get();
        }

        // Channel check
        if (channel == NotificationChannel.IN_APP && !settings.isNotifyInApp()) {
            return false;
        }
        if (channel == NotificationChannel.EMAIL && !settings.isNotifyEmail()) {
            return false;
        }

        // Category check
        return switch (category) {
            case TRIP -> settings.isNotifyTrip();
            case INVITATION -> settings.isNotifyInvitation();
            case JOIN_REQUEST -> settings.isNotifyJoinRequest();
            case REVIEW -> settings.isNotifyReview();
            case MESSAGE -> settings.isNotifyMessage();
            case EXPENSE -> settings.isNotifyExpense();
        };
    }

    @Override
    @Transactional(readOnly = true)
    public boolean allows(Long userId, String category, String channel) {
        if (userId == null || category == null || channel == null) {
            return false;
        }
        NotificationCategory catEnum;
        NotificationChannel chanEnum;
        try {
            catEnum = NotificationCategory.valueOf(category.trim().toUpperCase());
            chanEnum = NotificationChannel.valueOf(channel.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
        return allows(userId, catEnum, chanEnum);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean allows(String email, NotificationCategory category, NotificationChannel channel) {
        if (email == null) {
            return false;
        }
        return userRepository.findByEmail(email)
                .map(user -> allows(user.getId(), category, channel))
                .orElse(false);
    }
}

