package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Banner request form of a partner (UC136 submit, UC138 edit). */
public class BannerForm {

    @NotNull(message = "Hãy chọn vị trí đặt banner.")
    private AdEnums.Placement placement;

    /** Empty = nationwide. */
    @Size(max = 100)
    private String targetProvince;

    @NotBlank(message = "Hãy nhập tiêu đề banner.")
    @Size(max = 100, message = "Tiêu đề tối đa 100 ký tự.")
    private String title;

    @NotBlank(message = "Hãy nhập liên kết khi người dùng bấm vào banner.")
    @Size(max = 500, message = "Liên kết tối đa 500 ký tự.")
    @Pattern(regexp = "https?://\\S+", message = "Liên kết phải bắt đầu bằng http:// hoặc https://.")
    private String targetUrl;

    @NotNull(message = "Hãy nhập trần CPC mỗi kỳ.")
    @DecimalMin(value = "100000", message = "Trần CPC mỗi kỳ tối thiểu 100.000 đ.")
    private BigDecimal cpcCap;

    private boolean acceptTerms;

    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public String getTargetProvince() { return targetProvince; }
    public void setTargetProvince(String targetProvince) { this.targetProvince = targetProvince; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getTargetUrl() { return targetUrl; }
    public void setTargetUrl(String targetUrl) { this.targetUrl = targetUrl; }
    public BigDecimal getCpcCap() { return cpcCap; }
    public void setCpcCap(BigDecimal cpcCap) { this.cpcCap = cpcCap; }
    public boolean isAcceptTerms() { return acceptTerms; }
    public void setAcceptTerms(boolean acceptTerms) { this.acceptTerms = acceptTerms; }
}
