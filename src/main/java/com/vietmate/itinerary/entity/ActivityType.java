package com.vietmate.itinerary.entity;

/**
 * activities.activity_type (UC041, UC032):
 * PLACE = a place from the place database / map search, CUSTOM = a place the user typed in,
 * MEAL = a generic meal slot ("Ăn sáng / Ăn trưa / Ăn tối / Ăn khuya") with an estimated price range,
 * STAY = a generic overnight slot ("Về chỗ nghỉ") with an estimated price range.
 * A MEAL / STAY card stays MEAL / STAY when the owner picks a real restaurant or hotel for it.
 */
public enum ActivityType {
    PLACE, CUSTOM, MEAL, STAY;

    /** A meal or overnight slot whose price is a range estimated from the budget, not a ticket price. */
    public boolean isSlot() {
        return this == MEAL || this == STAY;
    }
}
