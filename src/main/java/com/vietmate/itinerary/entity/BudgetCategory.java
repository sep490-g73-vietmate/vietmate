package com.vietmate.itinerary.entity;

/** budget_items.category; the same names as expenses.category so that planned and actual can be compared (UC102, UC097). */
public enum BudgetCategory {
    FOOD("Ăn uống"), TRANSPORT("Di chuyển"), ACCOMMODATION("Lưu trú"), TICKET("Vé tham quan"), OTHER("Khác");

    private final String label;

    BudgetCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
