package com.vietmate.groupplan.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Form submitted by an ACTIVE trip member when suggesting a new activity (UC070, DR-30).
 */
public class CreateSuggestionForm {

    @NotBlank(message = "{groupplan.suggestions.validation.name.required}")
    @Size(max = 200, message = "{groupplan.suggestions.validation.name.max}")
    private String activityName;

    @Size(max = 500, message = "{groupplan.suggestions.validation.description.max}")
    private String description;

    @Size(max = 255, message = "{groupplan.suggestions.validation.place_id.max}")
    private String placeId;

    public String getActivityName() {
        return activityName;
    }

    public void setActivityName(String activityName) {
        this.activityName = activityName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPlaceId() {
        return placeId;
    }

    public void setPlaceId(String placeId) {
        this.placeId = placeId;
    }
}

