package com.vietmate.account.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_settings")
public class UserSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "profile_visibility", nullable = false, length = 20)
    private ProfileVisibility profileVisibility = ProfileVisibility.PUBLIC;

    @Column(name = "show_phone_number", nullable = false)
    private boolean showPhoneNumber = false;

    @Column(name = "show_date_of_birth", nullable = false)
    private boolean showDateOfBirth = false;

    @Column(name = "show_past_trips", nullable = false)
    private boolean showPastTrips = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "invite_permission", nullable = false, length = 20)
    private InvitePermission invitePermission = InvitePermission.EVERYONE;

    @Column(name = "notify_in_app", nullable = false)
    private boolean notifyInApp = true;

    @Column(name = "notify_email", nullable = false)
    private boolean notifyEmail = true;

    @Column(name = "notify_trip", nullable = false)
    private boolean notifyTrip = true;

    @Column(name = "notify_invitation", nullable = false)
    private boolean notifyInvitation = true;

    @Column(name = "notify_join_request", nullable = false)
    private boolean notifyJoinRequest = true;

    @Column(name = "notify_review", nullable = false)
    private boolean notifyReview = true;

    @Column(name = "notify_message", nullable = false)
    private boolean notifyMessage = true;

    @Column(name = "notify_expense", nullable = false)
    private boolean notifyExpense = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public UserSettings() {
    }

    public UserSettings(User user) {
        this.user = user;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (updatedAt == null) {
            updatedAt = LocalDateTime.now();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    // Getters and Setters

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}

