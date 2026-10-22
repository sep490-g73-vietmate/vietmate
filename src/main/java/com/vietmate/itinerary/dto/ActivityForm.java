package com.vietmate.itinerary.dto;

import jakarta.validation.constraints.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalTime;

/** One activity added or edited by hand (UC12); a place typed in by the user is a CUSTOM activity. */
public class ActivityForm {

    @NotBlank(message = "Vui lòng nhập tên địa điểm.")
    @Size(max = 200, message = "Tên địa điểm tối đa 200 ký tự.")
    private String placeName;

    @Size(max = 300, message = "Địa chỉ tối đa 300 ký tự.")
    private String address;

    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
    private LocalTime startTime;

    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
    private LocalTime endTime;

    @PositiveOrZero(message = "Chi phí không được âm.")
    @Digits(integer = 12, fraction = 0, message = "Chi phí tính theo đồng, tối đa 12 chữ số.")
    private BigDecimal estimatedCost;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
    private String details;

    /** Google place id when the place was picked from the search (place module); empty for a custom place. */
    private String placeId;

    public String getPlaceName() { return placeName; }
    public void setPlaceName(String placeName) { this.placeName = placeName; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }
    public BigDecimal getEstimatedCost() { return estimatedCost; }
    public void setEstimatedCost(BigDecimal estimatedCost) { this.estimatedCost = estimatedCost; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public String getPlaceId() { return placeId; }
    public void setPlaceId(String placeId) { this.placeId = placeId; }
}
