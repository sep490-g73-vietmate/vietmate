package com.vietmate.account.service.impl;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.UserSettingsService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserSettingsServiceImpl implements UserSettingsService {

    private final UserSettingsRepository repository;

    public UserSettingsServiceImpl(UserSettingsRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public UserSettings settingsOf(Long userId) {
        return repository.findByUserId(userId).orElseGet(() -> {
            try {
                return repository.saveAndFlush(new UserSettings(userId));
            } catch (DataIntegrityViolationException e) {
                // Created at the same moment by another request (uk_user_settings_user).
                return repository.findByUserId(userId).orElseThrow(() -> e);
            }
        });
    }

    @Override
    @Transactional
    public PrivacySettingsForm privacyForm(Long userId) {
        UserSettings s = settingsOf(userId);
        PrivacySettingsForm f = new PrivacySettingsForm();
        f.setProfileVisibility(s.getProfileVisibility());
        f.setShowPhoneNumber(s.isShowPhoneNumber());
        f.setShowDateOfBirth(s.isShowDateOfBirth());
        f.setShowPastTrips(s.isShowPastTrips());
        f.setInvitePermission(s.getInvitePermission());
        return f;
    }

    @Override
    @Transactional
    public NotificationSettingsForm notificationForm(Long userId) {
        UserSettings s = settingsOf(userId);
        NotificationSettingsForm f = new NotificationSettingsForm();
        f.setNotifyInApp(s.isNotifyInApp());
        f.setNotifyEmail(s.isNotifyEmail());
        f.setNotifyTrip(s.isNotifyTrip());
        f.setNotifyInvitation(s.isNotifyInvitation());
        f.setNotifyJoinRequest(s.isNotifyJoinRequest());
        f.setNotifyReview(s.isNotifyReview());
        f.setNotifyMessage(s.isNotifyMessage());
        f.setNotifyExpense(s.isNotifyExpense());
        return f;
    }

    @Override
    @Transactional
    public void updatePrivacy(Long userId, PrivacySettingsForm form) {
        if (form.getProfileVisibility() == null || form.getInvitePermission() == null) {
            throw new IllegalArgumentException("Visibility and invite permission are required");
        }
        UserSettings s = settingsOf(userId);
        s.setProfileVisibility(form.getProfileVisibility());
        s.setShowPhoneNumber(form.isShowPhoneNumber());
        s.setShowDateOfBirth(form.isShowDateOfBirth());
        s.setShowPastTrips(form.isShowPastTrips());
        s.setInvitePermission(form.getInvitePermission());
        repository.save(s);
    }

    @Override
    @Transactional
    public void updateNotifications(Long userId, NotificationSettingsForm form) {
        UserSettings s = settingsOf(userId);
        s.setNotifyInApp(form.isNotifyInApp());
        s.setNotifyEmail(form.isNotifyEmail());
        s.setNotifyTrip(form.isNotifyTrip());
        s.setNotifyInvitation(form.isNotifyInvitation());
        s.setNotifyJoinRequest(form.isNotifyJoinRequest());
        s.setNotifyReview(form.isNotifyReview());
        s.setNotifyMessage(form.isNotifyMessage());
        s.setNotifyExpense(form.isNotifyExpense());
        repository.save(s);
    }
}
