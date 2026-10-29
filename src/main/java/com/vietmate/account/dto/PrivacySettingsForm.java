package com.vietmate.account.dto;

import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
import com.vietmate.account.entity.UserSettings;
import jakarta.validation.constraints.NotNull;

public class PrivacySettingsForm {

    @NotNull(message = "{error.profileVisibility.required}")
    private ProfileVisibility profileVisibility = ProfileVisibility.PUBLIC;

    private boolean showPhoneNumber = false;

    private boolean showDateOfBirth = false;

    private boolean showPastTrips = true;

    @NotNull(message = "{error.invitePermission.required}")
    private InvitePermission invitePermission = InvitePermission.EVERYONE;

    public PrivacySettingsForm() {
    }

    public static PrivacySettingsForm fromEntity(UserSettings settings) {
        PrivacySettingsForm form = new PrivacySettingsForm();
        if (settings != null) {
            form.setProfileVisibility(settings.getProfileVisibility());
            form.setShowPhoneNumber(settings.isShowPhoneNumber());
            form.setShowDateOfBirth(settings.isShowDateOfBirth());
            form.setShowPastTrips(settings.isShowPastTrips());
            form.setInvitePermission(settings.getInvitePermission());
        }
        return form;
    }

    public void applyToEntity(UserSettings settings) {
        if (settings != null) {
            if (this.profileVisibility != null) {
                settings.setProfileVisibility(this.profileVisibility);
            }
            settings.setShowPhoneNumber(this.showPhoneNumber);
            settings.setShowDateOfBirth(this.showDateOfBirth);
            settings.setShowPastTrips(this.showPastTrips);
            if (this.invitePermission != null) {
                settings.setInvitePermission(this.invitePermission);
            }
        }
    }

    public ProfileVisibility getProfileVisibility() {
        return profileVisibility;
    }

    public void setProfileVisibility(ProfileVisibility profileVisibility) {
        this.profileVisibility = profileVisibility;
    }

    public boolean isShowPhoneNumber() {
        return showPhoneNumber;
    }

    public void setShowPhoneNumber(boolean showPhoneNumber) {
        this.showPhoneNumber = showPhoneNumber;
    }

    public boolean isShowDateOfBirth() {
        return showDateOfBirth;
    }

    public void setShowDateOfBirth(boolean showDateOfBirth) {
        this.showDateOfBirth = showDateOfBirth;
    }

    public boolean isShowPastTrips() {
        return showPastTrips;
    }

    public void setShowPastTrips(boolean showPastTrips) {
        this.showPastTrips = showPastTrips;
    }

    public InvitePermission getInvitePermission() {
        return invitePermission;
    }

    public void setInvitePermission(InvitePermission invitePermission) {
        this.invitePermission = invitePermission;
    }
}

