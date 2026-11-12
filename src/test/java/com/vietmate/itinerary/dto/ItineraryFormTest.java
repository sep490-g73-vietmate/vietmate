package com.vietmate.itinerary.dto;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** The owner types the budget of one person; the trip stores the group total (Bắc, 12/11/2026). */
class ItineraryFormTest {

    @Test
    void totalIsPerPersonTimesPartySize() {
        ItineraryForm f = new ItineraryForm();
        f.setBudgetPerPerson(new BigDecimal("2400000"));
        f.setPartySize(5);

        assertThat(f.getBudget()).isEqualByComparingTo("12000000");
    }

    @Test
    void totalFollowsANewPartySize() {
        ItineraryForm f = new ItineraryForm();
        f.setBudgetFromTotal(new BigDecimal("12000000"), 5);
        assertThat(f.getBudgetPerPerson()).isEqualByComparingTo("2400000");

        f.setPartySize(3);

        assertThat(f.getBudget()).isEqualByComparingTo("7200000");
    }

    @Test
    void storedTotalIsKeptWhenNoPerPersonAmountIsGiven() {
        ItineraryForm f = new ItineraryForm();
        f.setBudget(new BigDecimal("6000000"));
        f.setPartySize(4);

        assertThat(f.getBudget()).isEqualByComparingTo("6000000");
    }

    @Test
    void noBudgetStaysEmpty() {
        ItineraryForm f = new ItineraryForm();
        f.setBudgetFromTotal(null, 4);

        assertThat(f.getBudgetPerPerson()).isNull();
        assertThat(f.getBudget()).isNull();
    }

    @Test
    void perPersonIsRoundedToTheDong() {
        ItineraryForm f = new ItineraryForm();
        f.setBudgetFromTotal(new BigDecimal("10000000"), 3);

        assertThat(f.getBudgetPerPerson()).isEqualByComparingTo("3333333");
    }
}
