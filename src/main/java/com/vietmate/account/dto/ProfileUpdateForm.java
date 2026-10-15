package com.vietmate.account.dto;

import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

public class ProfileUpdateForm {

    @NotBlank(message = "Họ và tên không được để trống")
    @Size(max = 100, message = "Họ và tên không được vượt quá 100 ký tự")
    private String fullName;

    @Min(value = 1, message = "Độ tuổi không hợp lệ")
    @Max(value = 120, message = "Độ tuổi không được vượt quá 120")
    private Byte age;

    private Gender gender;

    @Size(max = 500, message = "Giới thiệu bản thân không được vượt quá 500 ký tự")
    private String bio;

    private BudgetLevel budgetLevel;

    private TravelStyle travelStyle;

    private List<String> interests = new ArrayList<>();

    private MultipartFile avatarFile;

    private String currentAvatarUrl;

    public ProfileUpdateForm() {
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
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

    public TravelStyle getTravelStyle() {
        return travelStyle;
    }

    public void setTravelStyle(TravelStyle travelStyle) {
        this.travelStyle = travelStyle;
    }

    public List<String> getInterests() {
        return interests;
    }

    public void setInterests(List<String> interests) {
        this.interests = interests != null ? interests : new ArrayList<>();
    }

    public MultipartFile getAvatarFile() {
        return avatarFile;
    }

    public void setAvatarFile(MultipartFile avatarFile) {
        this.avatarFile = avatarFile;
    }

    public String getCurrentAvatarUrl() {
        return currentAvatarUrl;
    }

    public void setCurrentAvatarUrl(String currentAvatarUrl) {
        this.currentAvatarUrl = currentAvatarUrl;
    }
}
