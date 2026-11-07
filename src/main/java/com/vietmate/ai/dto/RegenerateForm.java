package com.vietmate.ai.dto;

import jakarta.validation.constraints.Size;

/**
 * Form input for regenerating a day or session of an itinerary with AI (UC042, SCR-15).
 */
public class RegenerateForm {

    private int dayNumber = 1;

    private String scope = RegenerateScope.ALL_DAY.name();

    @Size(max = 300, message = "Yêu cầu thêm tối đa 300 ký tự.")
    private String note;

    public RegenerateForm() {
    }

    public RegenerateForm(int dayNumber, RegenerateScope scope, String note) {
        this.dayNumber = dayNumber <= 0 ? 1 : dayNumber;
        this.scope = scope == null ? RegenerateScope.ALL_DAY.name() : scope.name();
        this.note = note;
    }

    public int getDayNumber() {
        return dayNumber <= 0 ? 1 : dayNumber;
    }

    public void setDayNumber(int dayNumber) {
        this.dayNumber = dayNumber <= 0 ? 1 : dayNumber;
    }

    public String getScope() {
        return scope == null ? RegenerateScope.ALL_DAY.name() : scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public void setScope(RegenerateScope scope) {
        this.scope = scope == null ? RegenerateScope.ALL_DAY.name() : scope.name();
    }

    public RegenerateScope scopeEnum() {
        return RegenerateScope.fromCode(scope);
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
