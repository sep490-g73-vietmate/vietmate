package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A new price per valid click for one position (UC144). */
public class AdPriceForm {

    @NotNull(message = "Vui lòng chọn vị trí.")
    private AdEnums.Placement placement;

    @NotNull(message = "Vui lòng nhập giá mỗi lượt nhấp.")
    @DecimalMin(value = "100", message = "Giá mỗi lượt nhấp tối thiểu 100 đ.")
    @Digits(integer = 12, fraction = 0, message = "Giá phải là số nguyên, tối đa 12 chữ số.")
    private BigDecimal cpcPrice;

    @NotNull(message = "Vui lòng chọn ngày hiệu lực.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveFrom;

    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public BigDecimal getCpcPrice() { return cpcPrice; }
    public void setCpcPrice(BigDecimal cpcPrice) { this.cpcPrice = cpcPrice; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
}
