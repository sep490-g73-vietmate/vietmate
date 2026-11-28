package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.CostRange;
import com.vietmate.itinerary.service.TripCostEstimator.CostPlan;
import com.vietmate.itinerary.service.TripCostEstimator.CostRequest;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** UC041: meal / overnight prices split from the budget per person. */
class TripCostEstimatorTest {

    private final TripCostEstimator estimator = new TripCostEstimator();

    @Test
    void twoDaysOneNightSplitsTheBudgetAfterTheTickets() {
        CostPlan p = estimator.estimate(new CostRequest(2_000_000, 2, 1, 4, 200_000, Set.of(), false, Set.of()));

        // rest 1.800.000: lodging 40 % = 720.000, meals 45 % = 810.000 → 405.000 a day
        assertThat(p.stayPerNight()).isEqualTo(720_000);
        assertThat(p.days()).hasSize(2);
        assertThat(p.days().get(0).breakfast()).isEqualTo(80_000);
        assertThat(p.days().get(0).lunch()).isEqualTo(140_000);
        assertThat(p.days().get(0).dinner()).isEqualTo(180_000);
        assertThat(p.days().get(0).lateSnack()).isNull();
        assertThat(p.budgetLow()).isFalse();
        assertThat(p.groupCost(140_000)).isEqualTo(560_000);
        assertThat(p.totalPerPerson()).isLessThanOrEqualTo(2_000_000 - 200_000);
        assertThat(CostPlan.rangeText(140_000)).isEqualTo("110.000 – 170.000 đ / người");
    }

    @Test
    void budgetBelowTheFloorsIsFlaggedAndFloorsAreKept() {
        CostPlan p = estimator.estimate(new CostRequest(300_000, 3, 2, 2, 0, Set.of(), false, Set.of()));

        assertThat(p.budgetLow()).isTrue();
        assertThat(p.stayPerNight()).isEqualTo(TripCostEstimator.STAY_FLOOR);
        assertThat(p.days().get(0).breakfast()).isEqualTo(TripCostEstimator.BREAKFAST_FLOOR);
        assertThat(p.days().get(0).lunch()).isEqualTo(TripCostEstimator.LUNCH_FLOOR);
        assertThat(p.days().get(0).dinner()).isEqualTo(TripCostEstimator.DINNER_FLOOR);
    }

    @Test
    void dayTripHasNoLodgingAndGivesThatShareToTheMeals() {
        CostPlan p = estimator.estimate(new CostRequest(1_000_000, 1, 0, 1, 0, Set.of(), false, Set.of()));

        assertThat(p.stayPerNight()).isZero();
        // meals 85 % of 1.000.000: dinner 45 % = 382.500
        assertThat(p.days().get(0).dinner()).isEqualTo(380_000);
        assertThat(p.totalPerPerson()).isLessThanOrEqualTo(1_000_000);
    }

    @Test
    void skippedBreakfastLateSnackAndExtraReserve() {
        CostPlan normal = estimator.estimate(new CostRequest(3_000_000, 3, 2, 4, 0, Set.of(), false, Set.of()));
        CostPlan p = estimator.estimate(new CostRequest(3_000_000, 3, 2, 4, 0, Set.of(1), true, Set.of(1)));

        assertThat(p.days().get(0).breakfast()).isNull();
        assertThat(p.days().get(1).breakfast()).isNotNull();
        assertThat(p.days().get(0).lateSnack()).isNotNull();
        assertThat(p.days().get(1).lateSnack()).isNull();
        // extra reserve leaves less money for the meals, the same for the lodging
        assertThat(p.days().get(1).dinner()).isLessThan(normal.days().get(1).dinner());
        assertThat(p.stayPerNight()).isEqualTo(normal.stayPerNight());
    }

    @Test
    void noBudgetUsesTheDefaultPerDayAndIsNotFlagged() {
        CostPlan p = estimator.estimate(new CostRequest(0, 2, 1, 2, 0, null, false, null));

        assertThat(p.budgetLow()).isFalse();
        assertThat(p.stayPerNight()).isPositive();
    }

    @Test
    void rangeIsTwentyPercentAroundTheMiddleRoundedToTenThousand() {
        assertThat(CostRange.label(80_000)).isEqualTo("60.000 – 100.000 đ / người");
        assertThat(CostRange.label(720_000)).isEqualTo("580.000 – 860.000 đ / người");
        assertThat(CostRange.label(0)).isNull();
    }
}
