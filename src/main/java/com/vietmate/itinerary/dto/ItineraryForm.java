package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripTravelStyle;
import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Basic itinerary information (UC027, UC029, DR-08, DR-11): number of days / nights, optional travel dates
 * (fixed when the trip is published, UC046) and a budget range per person.
 */
public class ItineraryForm {

    public static final int MAX_DAYS = 30;

    @NotBlank(message = "Vui lòng nhập tên lịch trình.")
    @Size(max = 150, message = "Tên lịch trình tối đa 150 ký tự.")
    private String title;

    @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự.")
    private String description;

    @NotBlank(message = "Vui lòng nhập điểm đến.")
    @Size(max = 150, message = "Điểm đến tối đa 150 ký tự.")
    private String destination;

    /** MSG43: from 1 to 30 days. */
    @NotNull(message = "Vui lòng nhập số ngày.")
    @Min(value = 1, message = "Số ngày từ 1 đến 30.")
    @Max(value = MAX_DAYS, message = "Số ngày từ 1 đến 30.")
    private Integer dayCount;

    /** MSG04: equal to the number of days or one less. */
    @NotNull(message = "Vui lòng nhập số đêm.")
    @Min(value = 0, message = "Số đêm không hợp lệ.")
    private Integer nightCount;

    /** Optional; the end date follows from the number of days (DR-08). */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    /** Kept for the AI form, which still sends both dates; ignored when the number of days is given. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @PositiveOrZero(message = "Ngân sách không được âm.")
    @Digits(integer = 10, fraction = 0, message = "Ngân sách mỗi người tính theo đồng, tối đa 10 chữ số.")
    private BigDecimal budgetMinPerPerson;

    /** Upper value of the budget range per person; the group budget is this value x party size. */
    @PositiveOrZero(message = "Ngân sách không được âm.")
    @Digits(integer = 10, fraction = 0, message = "Ngân sách mỗi người tính theo đồng, tối đa 10 chữ số.")
    private BigDecimal budgetPerPerson;

    /** A group total sent by older forms (AI); used only when no per-person value is given. */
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

    /** Optional fixed special-requirement codes selected from the quick-pick popup (Việc 1). */
    private List<String> specialRequestCodes = new ArrayList<>();

    /** AI only (UC041): optional second destination; the last {@link #secondDays} days are spent there. */
    @Size(max = 100, message = "Điểm đến thứ hai tối đa 100 ký tự.")
    private String secondDestination;

    /** AI only: number of days at the second destination (default: half of the trip, at least 1). */
    private Integer secondDays;

    /** AI only: let the last day go to a well-known destination near the first one (trips of 3 days or more). */
    private boolean nearbyDay;

    /** Number of days to store: the given value, else the length of the given dates. */
    public int days() {
        if (dayCount != null) {
            return dayCount;
        }
        if (startDate != null && endDate != null) {
            return (int) (endDate.toEpochDay() - startDate.toEpochDay()) + 1;
        }
        return 1;
    }

    public int nights() {
        return nightCount != null ? nightCount : Math.max(0, days() - 1);
    }

    /** End date of the fixed travel dates, or null when no start date was given (DR-08). */
    public LocalDate computedEndDate() {
        return startDate == null ? null : startDate.plusDays(days() - 1L);
    }

    /** Group total: upper value per person x party size when given, else the total sent by the form. */
    public BigDecimal getBudget() {
        if (budgetPerPerson != null && partySize != null && partySize > 0) {
            return budgetPerPerson.multiply(BigDecimal.valueOf(partySize));
        }
        return budget;
    }

    /** Fills the range from what a trip stores (older trips only have the group total). */
    public void setBudgetRange(BigDecimal min, BigDecimal max, BigDecimal total, Integer people) {
        this.budget = total;
        this.budgetMinPerPerson = min;
        this.budgetPerPerson = max != null ? max
                : total == null || people == null || people < 1 ? total
                : total.divide(BigDecimal.valueOf(people), 0, RoundingMode.HALF_UP);
    }

    /** Kept for older callers: only the group total is known. */
    public void setBudgetFromTotal(BigDecimal total, Integer people) {
        setBudgetRange(null, null, total, people);
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) {
        this.description = description == null ? null : description.replace("\r\n", "\n").replace("\r", "\n");
    }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    public Integer getDayCount() { return dayCount; }
    public void setDayCount(Integer dayCount) { this.dayCount = dayCount; }
    public Integer getNightCount() { return nightCount; }
    public void setNightCount(Integer nightCount) { this.nightCount = nightCount; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public void setBudget(BigDecimal budget) { this.budget = budget; }
    public BigDecimal getBudgetMinPerPerson() { return budgetMinPerPerson; }
    public void setBudgetMinPerPerson(BigDecimal budgetMinPerPerson) { this.budgetMinPerPerson = budgetMinPerPerson; }
    public BigDecimal getBudgetPerPerson() { return budgetPerPerson; }
    public void setBudgetPerPerson(BigDecimal budgetPerPerson) { this.budgetPerPerson = budgetPerPerson; }
    public Integer getPartySize() { return partySize; }
    public void setPartySize(Integer partySize) { this.partySize = partySize; }
    public TripTravelStyle getTravelStyle() { return travelStyle; }
    public void setTravelStyle(TripTravelStyle travelStyle) { this.travelStyle = travelStyle; }
    public String getInterests() { return interests; }
    public void setInterests(String interests) {
        this.interests = interests == null ? null : interests.replace("\r\n", "\n").replace("\r", "\n");
    }
    public List<String> getSpecialRequestCodes() { return specialRequestCodes; }
    public void setSpecialRequestCodes(List<String> specialRequestCodes) {
        this.specialRequestCodes = specialRequestCodes == null ? new ArrayList<>() : new ArrayList<>(specialRequestCodes);
    }

    public String getSecondDestination() {
        return secondDestination;
    }

    public void setSecondDestination(String secondDestination) {
        this.secondDestination = secondDestination;
    }

    public Integer getSecondDays() {
        return secondDays;
    }

    public void setSecondDays(Integer secondDays) {
        this.secondDays = secondDays;
    }

    public boolean isNearbyDay() {
        return nearbyDay;
    }

    public void setNearbyDay(boolean nearbyDay) {
        this.nearbyDay = nearbyDay;
    }
}
