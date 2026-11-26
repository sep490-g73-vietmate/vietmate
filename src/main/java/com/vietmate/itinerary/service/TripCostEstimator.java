package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.CostRange;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits the budget per person into estimated prices of the generic meal and overnight cards (UC041):
 * the ticket prices of the chosen sights are taken first, the rest is split into lodging 40 %, meals 45 %
 * (breakfast 20 %, lunch 35 %, dinner 45 % of a day) and a reserve of 15 % (25 % with the "extra reserve"
 * option, the meals then get 35 %). Every slot has a floor and a cap; a budget that cannot pay the floors is
 * flagged as too low. Late-night snacks come out of the reserve. Called by the AI module through this service.
 */
@Service
public class TripCostEstimator {

    /** Budget per person and day used when the trip has no budget yet (same default as the AI planner). */
    public static final long DEFAULT_BUDGET_PER_DAY = 1_500_000L;

    static final double STAY_SHARE = 0.40;
    static final double MEAL_SHARE = 0.45;
    static final double RESERVE_SHARE = 0.15;
    static final double EXTRA_RESERVE_SHARE = 0.25;
    static final double BREAKFAST_SHARE = 0.20;
    static final double LUNCH_SHARE = 0.35;
    static final double DINNER_SHARE = 0.45;
    /** A late-night snack costs this part of the day's meal money, taken from the reserve. */
    static final double LATE_SNACK_SHARE = 0.15;

    static final long BREAKFAST_FLOOR = 30_000L, BREAKFAST_CAP = 300_000L;
    static final long LUNCH_FLOOR = 50_000L, LUNCH_CAP = 1_000_000L;
    static final long DINNER_FLOOR = 60_000L, DINNER_CAP = 1_500_000L;
    static final long SNACK_FLOOR = 30_000L, SNACK_CAP = 300_000L;
    static final long STAY_FLOOR = 150_000L, STAY_CAP = 3_000_000L;

    /**
     * What to estimate.
     *
     * @param budgetPerPerson upper value of the budget range per person (0 or less = no budget yet)
     * @param days            number of days (1 – 30)
     * @param nights          number of nights (days or days − 1)
     * @param partySize       people in the group
     * @param ticketPerPerson sum of the ticket prices of the chosen sights, per person
     * @param noBreakfastDays days without a breakfast card (arrival after breakfast, late start)
     * @param extraReserve    the "Chừa nhiều tiền dự phòng" option
     * @param lateNightDays   days with a late-night outing ("Ăn khuya" card)
     */
    public record CostRequest(long budgetPerPerson, int days, int nights, int partySize, long ticketPerPerson,
                              Set<Integer> noBreakfastDays, boolean extraReserve, Set<Integer> lateNightDays) {
        public CostRequest {
            days = Math.max(1, days);
            nights = Math.max(0, Math.min(nights, days));
            partySize = Math.max(1, partySize);
            ticketPerPerson = Math.max(0, ticketPerPerson);
            noBreakfastDays = noBreakfastDays == null ? Set.of() : Set.copyOf(noBreakfastDays);
            lateNightDays = lateNightDays == null ? Set.of() : Set.copyOf(lateNightDays);
        }
    }

    /** Middle prices per person of one day; null = no such card that day. */
    public record DayCost(int dayNumber, Long breakfast, long lunch, long dinner, Long lateSnack) {
    }

    /**
     * Result: per-person middle prices (rounded to 10.000 đ) of each day's meals and of each night.
     *
     * @param stayPerNight middle price per person of one night (0 when the trip has no night)
     * @param budgetLow    the budget cannot pay the tickets plus the floors of all cards
     */
    public record CostPlan(List<DayCost> days, long stayPerNight, int nights, int partySize, boolean budgetLow) {

        /** activities.estimated_cost of a card: the group cost of a per-person middle price. */
        public long groupCost(long perPersonMid) {
            return perPersonMid * partySize;
        }

        /** "120.000 – 180.000 đ / người", stored in activities.details of the card. */
        public static String rangeText(long perPersonMid) {
            return CostRange.label(perPersonMid);
        }

        /** Sum per person of every meal and night of the plan. */
        public long totalPerPerson() {
            long sum = stayPerNight * nights;
            for (DayCost d : days) {
                sum += d.lunch() + d.dinner() + (d.breakfast() == null ? 0 : d.breakfast())
                        + (d.lateSnack() == null ? 0 : d.lateSnack());
            }
            return sum;
        }
    }

    public CostPlan estimate(CostRequest r) {
        long budget = r.budgetPerPerson() > 0 ? r.budgetPerPerson() : DEFAULT_BUDGET_PER_DAY * r.days();
        double rest = Math.max(0, budget - r.ticketPerPerson());

        double reserve = r.extraReserve() ? EXTRA_RESERVE_SHARE : RESERVE_SHARE;
        double stayShare = r.nights() > 0 ? STAY_SHARE : 0;
        double mealShare = r.nights() > 0 ? (r.extraReserve() ? MEAL_SHARE - (EXTRA_RESERVE_SHARE - RESERVE_SHARE) : MEAL_SHARE)
                : 1 - reserve;   // a day trip has no lodging: the meals get that part

        long stayPerNight = r.nights() > 0 ? clamp(rest * stayShare / r.nights(), STAY_FLOOR, STAY_CAP) : 0;
        double mealsPerDay = rest * mealShare / r.days();

        List<DayCost> days = new ArrayList<>();
        long floors = (long) STAY_FLOOR * r.nights();
        for (int d = 1; d <= r.days(); d++) {
            boolean breakfast = !r.noBreakfastDays().contains(d);
            boolean snack = r.lateNightDays().contains(d);
            Long b = breakfast ? clamp(mealsPerDay * BREAKFAST_SHARE, BREAKFAST_FLOOR, BREAKFAST_CAP) : null;
            long l = clamp(mealsPerDay * LUNCH_SHARE, LUNCH_FLOOR, LUNCH_CAP);
            long di = clamp(mealsPerDay * DINNER_SHARE, DINNER_FLOOR, DINNER_CAP);
            Long s = snack ? clamp(mealsPerDay * LATE_SNACK_SHARE, SNACK_FLOOR, SNACK_CAP) : null;
            days.add(new DayCost(d, b, l, di, s));
            floors += (breakfast ? BREAKFAST_FLOOR : 0) + LUNCH_FLOOR + DINNER_FLOOR + (snack ? SNACK_FLOOR : 0);
        }
        boolean low = r.budgetPerPerson() > 0 && r.budgetPerPerson() < r.ticketPerPerson() + floors;
        return new CostPlan(List.copyOf(days), stayPerNight, r.nights(), r.partySize(), low);
    }

    private static long clamp(double amount, long floor, long cap) {
        return CostRange.round(Math.min(cap, Math.max(floor, amount)));
    }
}
