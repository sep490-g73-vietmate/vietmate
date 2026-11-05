package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A new price for one side of the home page (UC144). */
public class AdPriceForm {

    @NotNull(message = "Vui lòng chọn vị trí.")
    private AdEnums.Placement placement;

    @NotNull(message = "Vui lòng nhập phí cố định.")
    @DecimalMin(value = "0", message = "Phí cố định không được âm.")
    @Digits(integer = 12, fraction = 0, message = "Phí cố định phải là số nguyên, tối đa 12 chữ số.")
    private BigDecimal fixedFee;

    @NotNull(message = "Vui lòng nhập đơn giá CPC.")
    @DecimalMin(value = "0", message = "Đơn giá CPC không được âm.")
    @Digits(integer = 12, fraction = 0, message = "Đơn giá CPC phải là số nguyên, tối đa 12 chữ số.")
    private BigDecimal cpcPrice;

    @NotNull(message = "Vui lòng chọn ngày hiệu lực.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveFrom;

    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public BigDecimal getFixedFee() { return fixedFee; }
    public void setFixedFee(BigDecimal fixedFee) { this.fixedFee = fixedFee; }
    public BigDecimal getCpcPrice() { return cpcPrice; }
    public void setCpcPrice(BigDecimal cpcPrice) { this.cpcPrice = cpcPrice; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDate effectiveFrom) { this.effectiveFrom = effectiveFrom; }
}
