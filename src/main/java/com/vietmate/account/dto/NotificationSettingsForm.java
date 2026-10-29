package com.vietmate.account.dto;

import com.vietmate.account.entity.UserSettings;

public class NotificationSettingsForm {

    // Kênh nhận thông báo (Channels)
    private boolean notifyInApp = true;
    private boolean notifyEmail = true;

    // Loại thông báo (Categories)
    private boolean notifyTrip = true;
    private boolean notifyInvitation = true;
    private boolean notifyJoinRequest = true;
    private boolean notifyReview = true;
    private boolean notifyMessage = true;
    private boolean notifyExpense = true;

    public NotificationSettingsForm() {
    }

    public static NotificationSettingsForm fromEntity(UserSettings settings) {
        NotificationSettingsForm form = new NotificationSettingsForm();
        if (settings != null) {
            form.setNotifyInApp(settings.isNotifyInApp());
            form.setNotifyEmail(settings.isNotifyEmail());
            form.setNotifyTrip(settings.isNotifyTrip());
            form.setNotifyInvitation(settings.isNotifyInvitation());
            form.setNotifyJoinRequest(settings.isNotifyJoinRequest());
            form.setNotifyReview(settings.isNotifyReview());
            form.setNotifyMessage(settings.isNotifyMessage());
            form.setNotifyExpense(settings.isNotifyExpense());
        }
        return form;
    }

    public void applyToEntity(UserSettings settings) {
        if (settings != null) {
            settings.setNotifyInApp(this.notifyInApp);
            settings.setNotifyEmail(this.notifyEmail);
            settings.setNotifyTrip(this.notifyTrip);
            settings.setNotifyInvitation(this.notifyInvitation);
            settings.setNotifyJoinRequest(this.notifyJoinRequest);
            settings.setNotifyReview(this.notifyReview);
            settings.setNotifyMessage(this.notifyMessage);
            settings.setNotifyExpense(this.notifyExpense);
        }
    }

    public boolean isNotifyInApp() {
        return notifyInApp;
    }

    public void setNotifyInApp(boolean notifyInApp) {
        this.notifyInApp = notifyInApp;
    }

    public boolean isNotifyEmail() {
        return notifyEmail;
    }

    public void setNotifyEmail(boolean notifyEmail) {
        this.notifyEmail = notifyEmail;
    }

    public boolean isNotifyTrip() {
        return notifyTrip;
    }

    public void setNotifyTrip(boolean notifyTrip) {
        this.notifyTrip = notifyTrip;
    }

    public boolean isNotifyInvitation() {
        return notifyInvitation;
    }

    public void setNotifyInvitation(boolean notifyInvitation) {
        this.notifyInvitation = notifyInvitation;
    }

    public boolean isNotifyJoinRequest() {
        return notifyJoinRequest;
    }

    public void setNotifyJoinRequest(boolean notifyJoinRequest) {
        this.notifyJoinRequest = notifyJoinRequest;
    }

    public boolean isNotifyReview() {
        return notifyReview;
    }

    public void setNotifyReview(boolean notifyReview) {
        this.notifyReview = notifyReview;
    }

    public boolean isNotifyMessage() {
        return notifyMessage;
    }

    public void setNotifyMessage(boolean notifyMessage) {
        this.notifyMessage = notifyMessage;
    }

    public boolean isNotifyExpense() {
        return notifyExpense;
    }

    public void setNotifyExpense(boolean notifyExpense) {
        this.notifyExpense = notifyExpense;
    }
}

