package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripTravelStyle;
import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Basic itinerary information (UC12, DR-08, DR-11). */
public class ItineraryForm {

    @NotBlank(message = "Vui lòng nhập tên lịch trình.")
    @Size(max = 150, message = "Tên lịch trình tối đa 150 ký tự.")
    private String title;

    @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự.")
    private String description;

    @NotBlank(message = "Vui lòng nhập điểm đến.")
    @Size(max = 150, message = "Điểm đến tối đa 150 ký tự.")
    private String destination;

    @NotNull(message = "Vui lòng chọn ngày bắt đầu.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "Vui lòng chọn ngày kết thúc.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @PositiveOrZero(message = "Ngân sách không được âm.")
    @Digits(integer = 12, fraction = 0, message = "Ngân sách tính theo đồng, tối đa 12 chữ số.")
    private BigDecimal budget;

    @NotNull(message = "Vui lòng nhập số người.")
    @Min(value = 1, message = "Số người ít nhất là 1.")
    @Max(value = 50, message = "Số người tối đa là 50.")
    private Integer partySize = 1;

    private TripTravelStyle travelStyle;

    @Size(max = 500, message = "Sở thích tối đa 500 ký tự.")
    private String interests;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getBudget() { return budget; }
    public void setBudget(BigDecimal budget) { this.budget = budget; }
    public Integer getPartySize() { return partySize; }
    public void setPartySize(Integer partySize) { this.partySize = partySize; }
    public TripTravelStyle getTravelStyle() { return travelStyle; }
    public void setTravelStyle(TripTravelStyle travelStyle) { this.travelStyle = travelStyle; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) { this.interests = interests; }
}
