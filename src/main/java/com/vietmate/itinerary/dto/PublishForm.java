package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripTravelStyle;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Companion criteria and open places set when publishing (UC046, SCR-19, GBR-21). */
public class PublishForm {

    @NotNull(message = "Hãy nhập số chỗ trống.")
    @Min(value = 1, message = "Cần ít nhất 1 chỗ trống để công khai.")
    @Max(value = 50, message = "Tối đa 50 chỗ trống.")
    private Integer openSlots = 1;

    @Min(value = 1, message = "Tuổi không hợp lệ.")
    @Max(value = 120, message = "Tuổi không hợp lệ.")
    private Integer minAge;

    @Min(value = 1, message = "Tuổi không hợp lệ.")
    @Max(value = 120, message = "Tuổi không hợp lệ.")
    private Integer maxAge;

    /** ANY, MALE or FEMALE. */
    private String gender = "ANY";

    @Min(value = 0, message = "Ngân sách không được âm.")
    private BigDecimal minBudget;

    @Min(value = 0, message = "Ngân sách không được âm.")
    private BigDecimal maxBudget;

    @Size(max = 500, message = "Tối đa 500 ký tự.")
    private String interests;

    private TripTravelStyle travelStyle;

    /** UC046 step 2: travel start date, required when the itinerary has no dates yet; the end follows the number of days. */
    @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
    private java.time.LocalDate startDate;

    public java.time.LocalDate getStartDate() { return startDate; }
    public void setStartDate(java.time.LocalDate startDate) { this.startDate = startDate; }

    public Integer getOpenSlots() { return openSlots; }
    public void setOpenSlots(Integer openSlots) { this.openSlots = openSlots; }
    public Integer getMinAge() { return minAge; }
    public void setMinAge(Integer minAge) { this.minAge = minAge; }
    public Integer getMaxAge() { return maxAge; }
    public void setMaxAge(Integer maxAge) { this.maxAge = maxAge; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public BigDecimal getMinBudget() { return minBudget; }
    public void setMinBudget(BigDecimal minBudget) { this.minBudget = minBudget; }
    public BigDecimal getMaxBudget() { return maxBudget; }
    public void setMaxBudget(BigDecimal maxBudget) { this.maxBudget = maxBudget; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) { this.interests = interests; }
    public TripTravelStyle getTravelStyle() { return travelStyle; }
    public void setTravelStyle(TripTravelStyle travelStyle) { this.travelStyle = travelStyle; }
}
