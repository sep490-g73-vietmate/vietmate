package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.BudgetCategory;

import java.util.List;

/**
 * UC102 budget per category of a trip: planned amounts of the Trip Owner next to the actual spending of the group (UC097).
 *
 * @param groupBudget the trip budget for the whole group (upper budget per person × planned party size), or null
 */
public record BudgetView(Long tripId, String title, boolean canEdit, int partySize, Long groupBudget, List<Line> lines) {

    /** One category; actual = sum of the group expenses of that category. */
    public record Line(BudgetCategory category, long planned, long actual) {

        public long left() {
            return planned - actual;
        }

        /** Width of the bar on the page, 0 – 100. */
        public int percent() {
            if (planned <= 0) {
                return actual > 0 ? 100 : 0;
            }
            return (int) Math.min(100, actual * 100 / planned);
        }

        public boolean over() {
            return planned > 0 && actual > planned;
        }
    }

    public long plannedTotal() {
        return lines.stream().mapToLong(Line::planned).sum();
    }

    public long actualTotal() {
        return lines.stream().mapToLong(Line::actual).sum();
    }

    public long plannedPerPerson() {
        return partySize > 0 ? Math.round((double) plannedTotal() / partySize) : plannedTotal();
    }

    /** The categories add up to more than the trip budget. */
    public boolean overGroupBudget() {
        return groupBudget != null && groupBudget > 0 && plannedTotal() > groupBudget;
    }
}
