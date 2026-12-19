package com.vietmate.account.dto;

/** UC015 Notification settings: two channels and one switch per kind of notification. */
public class NotificationSettingsForm {

    private boolean notifyInApp = true;
    private boolean notifyEmail = true;
    private boolean notifyTrip = true;
    private boolean notifyInvitation = true;
    private boolean notifyJoinRequest = true;
    private boolean notifyReview = true;
    private boolean notifyMessage = true;
    private boolean notifyExpense = true;

    public boolean isNotifyInApp() { return notifyInApp; }
    public void setNotifyInApp(boolean notifyInApp) { this.notifyInApp = notifyInApp; }
    public boolean isNotifyEmail() { return notifyEmail; }
    public void setNotifyEmail(boolean notifyEmail) { this.notifyEmail = notifyEmail; }
    public boolean isNotifyTrip() { return notifyTrip; }
    public void setNotifyTrip(boolean notifyTrip) { this.notifyTrip = notifyTrip; }
    public boolean isNotifyInvitation() { return notifyInvitation; }
    public void setNotifyInvitation(boolean notifyInvitation) { this.notifyInvitation = notifyInvitation; }
    public boolean isNotifyJoinRequest() { return notifyJoinRequest; }
    public void setNotifyJoinRequest(boolean notifyJoinRequest) { this.notifyJoinRequest = notifyJoinRequest; }
    public boolean isNotifyReview() { return notifyReview; }
    public void setNotifyReview(boolean notifyReview) { this.notifyReview = notifyReview; }
    public boolean isNotifyMessage() { return notifyMessage; }
    public void setNotifyMessage(boolean notifyMessage) { this.notifyMessage = notifyMessage; }
    public boolean isNotifyExpense() { return notifyExpense; }
    public void setNotifyExpense(boolean notifyExpense) { this.notifyExpense = notifyExpense; }
}
