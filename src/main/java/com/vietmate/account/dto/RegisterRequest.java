package com.vietmate.account.dto;

import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class RegisterRequest {

    @NotBlank(message = "{error.fullName.required}")
    @Size(max = 100, message = "{error.fullName.size}")
    private String fullName;

    /**
     * Account handle (@an.nguyen) used to invite or suggest a member. Sign-in uses the e-mail, so the
     * register form no longer asks for it (Bắc, 12/11/2026): when empty it is made from the e-mail.
     */
    @Pattern(
        regexp = "^$|^[a-zA-Z0-9._]{3,50}$",
        message = "{error.username.format}"
    )
    private String username;

    @NotBlank(message = "{error.email.required}")
    @Email(regexp = "^[^@\\s]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$", message = "{error.email.invalid}")
    @Size(max = 100, message = "{error.email.invalid}")
    private String email;

    @NotBlank(message = "{error.password.required}")
    @Pattern(
        regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$",
        message = "{MSG12}"
    )
    private String password;

    @NotBlank(message = "{error.confirmPassword.required}")
    private String confirmPassword;

    @NotNull(message = "{error.dob.required}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateOfBirth;

    @NotNull(message = "{error.gender.required}")
    private Gender gender;

    @NotEmpty(message = "{error.interests.required}")
    private List<String> interests = new ArrayList<>();

    @NotNull(message = "{error.travelStyle.required}")
    private TravelStyle travelStyle;

    /** No longer asked on the form (Bắc 12/11/2026): only the budget amount is used; kept for old data. */
    private BudgetLevel budgetLevel;

    @NotNull(message = "{error.budget.required}")
    @DecimalMin(value = "0", message = "{error.budget.negative}")
    @Digits(integer = 12, fraction = 0, message = "{error.budget.max}")
    private BigDecimal budget;

    @AssertTrue(message = "Bạn cần đồng ý với Điều khoản dịch vụ và Chính sách quyền riêng tư")
    private boolean agreeTerms = false;

    public RegisterRequest() {
    }

    public RegisterRequest(String fullName, String email, String password, String confirmPassword, boolean agreeTerms) {
        this.fullName = fullName;
        this.email = email;
        this.password = password;
        this.confirmPassword = confirmPassword;
        this.agreeTerms = agreeTerms;
    }

    public RegisterRequest(String fullName, String username, String email, String password, String confirmPassword, boolean agreeTerms) {
        this.fullName = fullName;
        this.username = username;
        this.email = email;
        this.password = password;
        this.confirmPassword = confirmPassword;
        this.agreeTerms = agreeTerms;
    }

    public RegisterRequest(String fullName,
                           String username,
                           String email,
                           String password,
                           String confirmPassword,
                           LocalDate dateOfBirth,
                           Gender gender,
                           List<String> interests,
                           TravelStyle travelStyle,
                           BudgetLevel budgetLevel,
                           BigDecimal budget,
                           boolean agreeTerms) {
        this.fullName = fullName;
        this.username = username;
        this.email = email;
        this.password = password;
        this.confirmPassword = confirmPassword;
        this.dateOfBirth = dateOfBirth;
        this.gender = gender;
        this.interests = interests != null ? new ArrayList<>(interests) : new ArrayList<>();
        this.travelStyle = travelStyle;
        this.budgetLevel = budgetLevel;
        this.budget = budget;
        this.agreeTerms = agreeTerms;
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

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public List<String> getInterests() {
        return interests;
    }

    public void setInterests(List<String> interests) {
        this.interests = interests != null ? new ArrayList<>(interests) : new ArrayList<>();
    }

    public TravelStyle getTravelStyle() {
        return travelStyle;
    }

    public void setTravelStyle(TravelStyle travelStyle) {
        this.travelStyle = travelStyle;
    }

    public BudgetLevel getBudgetLevel() {
        return budgetLevel;
    }

    public void setBudgetLevel(BudgetLevel budgetLevel) {
        this.budgetLevel = budgetLevel;
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public void setBudget(BigDecimal budget) {
        this.budget = budget;
    }

    public boolean isAgreeTerms() {
        return agreeTerms;
    }

    public void setAgreeTerms(boolean agreeTerms) {
        this.agreeTerms = agreeTerms;
    }
}
