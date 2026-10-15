package com.vietmate.account.dto;

import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class PublicProfileDto {

    private Long id;
    private String fullName;
    private String username;
    private String avatarUrl;
    private boolean isVerified;
    private boolean emailVerified;
    private LocalDateTime createdAt;
    private String memberSinceFormatted;

    private Byte age;
    private Gender gender;
    private String genderFormatted;
    private String bio;

    private BudgetLevel budgetLevel;
    private String budgetLevelFormatted;

    private TravelStyle travelStyle;
    private String travelStyleFormatted;

    private List<String> interests = new ArrayList<>();

    private Double averageRating;
    private String ratingFormatted;
    private Long reviewCount = 0L;

    private boolean isOwnProfile;

    public PublicProfileDto() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public boolean isVerified() {
        return isVerified;
    }

    public void setVerified(boolean verified) {
        isVerified = verified;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(boolean emailVerified) {
        this.emailVerified = emailVerified;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getMemberSinceFormatted() {
        return memberSinceFormatted;
    }

    public void setMemberSinceFormatted(String memberSinceFormatted) {
        this.memberSinceFormatted = memberSinceFormatted;
    }

    public Byte getAge() {
        return age;
    }

    public void setAge(Byte age) {
        this.age = age;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public String getGenderFormatted() {
        return genderFormatted;
    }

    public void setGenderFormatted(String genderFormatted) {
        this.genderFormatted = genderFormatted;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public BudgetLevel getBudgetLevel() {
        return budgetLevel;
    }

    public void setBudgetLevel(BudgetLevel budgetLevel) {
        this.budgetLevel = budgetLevel;
    }

    public String getBudgetLevelFormatted() {
        return budgetLevelFormatted;
    }

    public void setBudgetLevelFormatted(String budgetLevelFormatted) {
        this.budgetLevelFormatted = budgetLevelFormatted;
    }

    public TravelStyle getTravelStyle() {
        return travelStyle;
    }

    public void setTravelStyle(TravelStyle travelStyle) {
        this.travelStyle = travelStyle;
    }

    public String getTravelStyleFormatted() {
        return travelStyleFormatted;
    }

    public void setTravelStyleFormatted(String travelStyleFormatted) {
        this.travelStyleFormatted = travelStyleFormatted;
    }

    public List<String> getInterests() {
        return interests;
    }

    public void setInterests(List<String> interests) {
        this.interests = interests != null ? interests : new ArrayList<>();
    }

    public Double getAverageRating() {
        return averageRating;
    }

    public void setAverageRating(Double averageRating) {
        this.averageRating = averageRating;
    }

    public String getRatingFormatted() {
        return ratingFormatted;
    }

    public void setRatingFormatted(String ratingFormatted) {
        this.ratingFormatted = ratingFormatted;
    }

    public Long getReviewCount() {
        return reviewCount;
    }

    public void setReviewCount(Long reviewCount) {
        this.reviewCount = reviewCount != null ? reviewCount : 0L;
    }

    public boolean isOwnProfile() {
        return isOwnProfile;
    }

    public void setOwnProfile(boolean ownProfile) {
        isOwnProfile = ownProfile;
    }
}
