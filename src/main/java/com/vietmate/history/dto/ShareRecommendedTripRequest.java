package com.vietmate.history.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class ShareRecommendedTripRequest {

    @Size(max = 150, message = "{history.recommend.title.max}")
    private String title;

    private String summary;

    public ShareRecommendedTripRequest() {
    }

    public ShareRecommendedTripRequest(String title, String summary) {
        this.title = title;
        this.summary = summary;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }
}
