package com.vietmate.advertising.dto;

import com.vietmate.advertising.entity.AdEnums;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Campaign form SCR-55 (UC136 create, UC138 edit): target, budget and schedule, and on creation up to three banners
 * (titles and links here, images as the request parts "images").
 */
public class CampaignForm {

    @NotBlank(message = "Hãy đặt tên chiến dịch.")
    @Size(max = 100, message = "Tên chiến dịch tối đa 100 ký tự.")
    private String name;

    @NotNull(message = "Hãy chọn vị trí hiển thị.")
    private AdEnums.Placement placement;

    /** Empty = nationwide. */
    @Size(max = 100)
    private String targetProvince;

    @NotNull(message = "Hãy chọn ngày bắt đầu.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotNull(message = "Hãy nhập ngân sách ngày.")
    @Digits(integer = 12, fraction = 0, message = "Ngân sách là số nguyên đồng.")
    private BigDecimal dailyBudget;

    @Digits(integer = 12, fraction = 0, message = "Ngân sách là số nguyên đồng.")
    private BigDecimal totalBudget;

    private List<String> bannerTitles = new ArrayList<>(List.of("", "", ""));
    private List<String> bannerUrls = new ArrayList<>(List.of("", "", ""));

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public AdEnums.Placement getPlacement() { return placement; }
    public void setPlacement(AdEnums.Placement placement) { this.placement = placement; }
    public String getTargetProvince() { return targetProvince; }
    public void setTargetProvince(String targetProvince) { this.targetProvince = targetProvince; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public BigDecimal getDailyBudget() { return dailyBudget; }
    public void setDailyBudget(BigDecimal dailyBudget) { this.dailyBudget = dailyBudget; }
    public BigDecimal getTotalBudget() { return totalBudget; }
    public void setTotalBudget(BigDecimal totalBudget) { this.totalBudget = totalBudget; }
    public List<String> getBannerTitles() { return bannerTitles; }
    public void setBannerTitles(List<String> bannerTitles) { this.bannerTitles = bannerTitles; }
    public List<String> getBannerUrls() { return bannerUrls; }
    public void setBannerUrls(List<String> bannerUrls) { this.bannerUrls = bannerUrls; }
}
