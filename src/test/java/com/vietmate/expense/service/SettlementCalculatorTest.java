package com.vietmate.expense.service;

import com.vietmate.expense.service.SettlementCalculator.ExpenseLine;
import com.vietmate.expense.service.SettlementCalculator.PaymentLine;
import com.vietmate.expense.service.SettlementCalculator.Totals;
import com.vietmate.expense.service.SettlementCalculator.Transfer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class SettlementCalculatorTest {

    @Test
    @DisplayName("DR-23: equal split gives the đồng that cannot be divided to the payer; the parts add up exactly")
    void equalSplit() {
        Map<Long, Long> parts = SettlementCalculator.splitEqually(100_000, List.of(1L, 2L, 3L), 3L);
        assertThat(parts).containsExactly(Map.entry(1L, 33_333L), Map.entry(2L, 33_333L), Map.entry(3L, 33_334L));
        assertThat(parts.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(100_000);

        // The payer does not share the expense: the remainder goes to the first person.
        assertThat(SettlementCalculator.splitEqually(100, List.of(5L, 6L, 7L), 9L))
                .containsExactly(Map.entry(5L, 34L), Map.entry(6L, 33L), Map.entry(7L, 33L));
    }

    @Test
    @DisplayName("Balance = paid - shares + payments sent - payments received; balances add up to 0")
    void balances() {
        // An pays 300k for An, Bình, Chi; Bình pays 90k for Bình and Chi.
        List<ExpenseLine> expenses = List.of(
                new ExpenseLine(1L, 300_000, Map.of(1L, 100_000L, 2L, 100_000L, 3L, 100_000L)),
                new ExpenseLine(2L, 90_000, Map.of(2L, 45_000L, 3L, 45_000L)));
        // Chi already gave An 50k (confirmed).
        Map<Long, Totals> totals = SettlementCalculator.totals(expenses, List.of(new PaymentLine(3L, 1L, 50_000)));

        assertThat(totals.get(1L).balance()).isEqualTo(300_000 - 100_000 - 50_000);   // gets back 150k
        assertThat(totals.get(2L).balance()).isEqualTo(90_000 - 145_000);             // owes 55k
        assertThat(totals.get(3L).balance()).isEqualTo(-145_000 + 50_000);            // owes 95k
        assertThat(totals.values().stream().mapToLong(Totals::balance).sum()).isZero();
    }

    @Test
    @DisplayName("Transfers: biggest debtor pays biggest creditor")
    void transfers() {
        Map<Long, Long> balances = new LinkedHashMap<>();
        balances.put(1L, 150_000L);
        balances.put(2L, -55_000L);
        balances.put(3L, -95_000L);

        assertThat(SettlementCalculator.transfers(balances)).containsExactly(
                new Transfer(3L, 1L, 95_000), new Transfer(2L, 1L, 55_000));
    }

    @Test
    @DisplayName("Nothing to do when everybody is settled")
    void settled() {
        assertThat(SettlementCalculator.transfers(Map.of(1L, 0L, 2L, 0L))).isEmpty();
    }

    @Test
    @DisplayName("Random groups: at most n - 1 transfers and every balance ends at 0")
    void randomGroupsAreFullySettled() {
        Random random = new Random(42);
        for (int round = 0; round < 500; round++) {
            int n = 2 + random.nextInt(9);
            Map<Long, Long> balances = new HashMap<>();
            long sum = 0;
            for (long u = 1; u < n; u++) {
                long b = random.nextInt(2_000_001) - 1_000_000;
                balances.put(u, b);
                sum += b;
            }
            balances.put((long) n, -sum);

            List<Transfer> transfers = SettlementCalculator.transfers(balances);

            assertThat(transfers.size()).isLessThanOrEqualTo(n - 1);
            Map<Long, Long> after = new HashMap<>(balances);
            for (Transfer t : transfers) {
                assertThat(t.amount()).isPositive();
                after.merge(t.from(), t.amount(), Long::sum);
                after.merge(t.to(), -t.amount(), Long::sum);
            }
            assertThat(after.values()).allMatch(v -> v == 0);
        }
    }
}
