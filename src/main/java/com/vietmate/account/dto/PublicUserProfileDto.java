package com.vietmate.account.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class PublicUserProfileDto {

    private Long id;
    private String username;
    private String fullName;
    private String avatarUrl;
    private boolean verified;
    private double averageRating;
    private int reviewCount;
    private int completedTripsCount;

    // True if target user's visibility setting blocks this viewer (private mode)
    private boolean privateProfile;

    // Detailed profile fields (only relevant when privateProfile is false)
    private String bio;
    private String genderDisplay;
    private String travelStyleDisplay;
    private String budgetLevelDisplay;
    private String specialNeeds;
    private List<String> interests = new ArrayList<>();

    // Granular visibility flags
    private boolean showPhone;
    private String phoneNumber;

    private boolean showDob;
    private LocalDate dateOfBirth;
    private Integer age;

    private boolean showPastTrips;
    private List<PastTripSummaryDto> pastTrips = new ArrayList<>();

    public PublicUserProfileDto() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public double getAverageRating() {
        return averageRating;
    }

    public void setAverageRating(double averageRating) {
        this.averageRating = averageRating;
    }

    public int getReviewCount() {
        return reviewCount;
    }

    public void setReviewCount(int reviewCount) {
        this.reviewCount = reviewCount;
    }

    public int getCompletedTripsCount() {
        return completedTripsCount;
    }

    public void setCompletedTripsCount(int completedTripsCount) {
        this.completedTripsCount = completedTripsCount;
    }

    public boolean isPrivateProfile() {
        return privateProfile;
    }

    public void setPrivateProfile(boolean privateProfile) {
        this.privateProfile = privateProfile;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getGenderDisplay() {
        return genderDisplay;
    }

    public void setGenderDisplay(String genderDisplay) {
        this.genderDisplay = genderDisplay;
    }

    public String getTravelStyleDisplay() {
        return travelStyleDisplay;
    }

    public void setTravelStyleDisplay(String travelStyleDisplay) {
        this.travelStyleDisplay = travelStyleDisplay;
    }

    public String getBudgetLevelDisplay() {
        return budgetLevelDisplay;
    }

    public void setBudgetLevelDisplay(String budgetLevelDisplay) {
        this.budgetLevelDisplay = budgetLevelDisplay;
    }

    public String getSpecialNeeds() {
        return specialNeeds;
    }

    public void setSpecialNeeds(String specialNeeds) {
        this.specialNeeds = specialNeeds;
    }

    public List<String> getInterests() {
        return interests;
    }

    public void setInterests(List<String> interests) {
        this.interests = interests;
    }

    public boolean isShowPhone() {
        return showPhone;
    }

    public void setShowPhone(boolean showPhone) {
        this.showPhone = showPhone;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public boolean isShowDob() {
        return showDob;
    }

    public void setShowDob(boolean showDob) {
        this.showDob = showDob;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Integer getAge() {
        return age;
    }

    public void setAge(Integer age) {
        this.age = age;
    }

    public boolean isShowPastTrips() {
        return showPastTrips;
    }

    public void setShowPastTrips(boolean showPastTrips) {
        this.showPastTrips = showPastTrips;
    }

    public List<PastTripSummaryDto> getPastTrips() {
        return pastTrips;
    }

    public void setPastTrips(List<PastTripSummaryDto> pastTrips) {
        this.pastTrips = pastTrips;
    }
}

