package com.vietmate.account.dto;

import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
import jakarta.validation.constraints.NotNull;

/** UC014 Privacy settings. */
public class PrivacySettingsForm {

    @NotNull(message = "Vui lòng chọn ai được xem hồ sơ.")
    private ProfileVisibility profileVisibility = ProfileVisibility.PUBLIC;
    private boolean showPhoneNumber;
    private boolean showDateOfBirth;
    private boolean showPastTrips = true;
    @NotNull(message = "Vui lòng chọn ai được mời bạn.")
    private InvitePermission invitePermission = InvitePermission.EVERYONE;

    public ProfileVisibility getProfileVisibility() { return profileVisibility; }
    public void setProfileVisibility(ProfileVisibility profileVisibility) { this.profileVisibility = profileVisibility; }
    public boolean isShowPhoneNumber() { return showPhoneNumber; }
    public void setShowPhoneNumber(boolean showPhoneNumber) { this.showPhoneNumber = showPhoneNumber; }
    public boolean isShowDateOfBirth() { return showDateOfBirth; }
    public void setShowDateOfBirth(boolean showDateOfBirth) { this.showDateOfBirth = showDateOfBirth; }
    public boolean isShowPastTrips() { return showPastTrips; }
    public void setShowPastTrips(boolean showPastTrips) { this.showPastTrips = showPastTrips; }
    public InvitePermission getInvitePermission() { return invitePermission; }
    public void setInvitePermission(InvitePermission invitePermission) { this.invitePermission = invitePermission; }
}
