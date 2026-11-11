package com.vietmate.expense.service;

import com.vietmate.expense.service.DebtCalculator.ExpenseLine;
import com.vietmate.expense.service.DebtCalculator.PaymentLine;
import com.vietmate.expense.service.DebtCalculator.Totals;
import com.vietmate.expense.service.DebtCalculator.Transfer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/** GBR-23 (UC098) and DR-23: the pure arithmetic of the expense book, no repository involved. */
class DebtCalculatorTest {

    private static final Long AN = 1L, BINH = 2L, CHI = 3L;

    @Test
    @DisplayName("GBR-23 example: An +800k, Bình -100k, Chi -700k; Chi pays An 700k and Bình pays An 100k (2 transfers)")
    void gbr23Example() {
        // An pays the hotel 1.500.000, Bình pays the food 600.000, Chi pays nothing; everybody carries 700.000
        List<ExpenseLine> expenses = List.of(
                new ExpenseLine(AN, 1_500_000, DebtCalculator.splitEqually(1_500_000, List.of(AN, BINH, CHI), AN)),
                new ExpenseLine(BINH, 600_000, DebtCalculator.splitEqually(600_000, List.of(AN, BINH, CHI), BINH)));
        Map<Long, Long> balances = new LinkedHashMap<>();
        DebtCalculator.totals(expenses, List.of()).forEach((u, t) -> balances.put(u, t.balance()));

        assertThat(balances).containsExactly(Map.entry(AN, 800_000L), Map.entry(BINH, -100_000L), Map.entry(CHI, -700_000L));
        assertThat(DebtCalculator.transfers(balances)).containsExactly(
                new Transfer(CHI, AN, 700_000), new Transfer(BINH, AN, 100_000));
    }

    @Test
    @DisplayName("GBR-23: only CONFIRMED settlements change balances: after Chi's 700k is confirmed only Bình owes")
    void confirmedSettlementChangesBalances() {
        List<ExpenseLine> expenses = List.of(
                new ExpenseLine(AN, 1_500_000, Map.of(AN, 500_000L, BINH, 500_000L, CHI, 500_000L)),
                new ExpenseLine(BINH, 600_000, Map.of(AN, 200_000L, BINH, 200_000L, CHI, 200_000L)));
        Map<Long, Totals> t = DebtCalculator.totals(expenses, List.of(new PaymentLine(CHI, AN, 700_000)));

        assertThat(t.get(AN).balance()).isEqualTo(100_000);
        assertThat(t.get(BINH).balance()).isEqualTo(-100_000);
        assertThat(t.get(CHI).balance()).isZero();
    }

    @Test
    @DisplayName("a group of one: the payer carries everything, nobody owes, no transfer")
    void oneMember() {
        Map<Long, Totals> t = DebtCalculator.totals(List.of(new ExpenseLine(AN, 300_000, Map.of(AN, 300_000L))), List.of());
        assertThat(t.get(AN).balance()).isZero();
        assertThat(DebtCalculator.transfers(Map.of(AN, 0L))).isEmpty();
    }


    @Test
    @DisplayName("UC114, DR-23: equal split gives the đồng that cannot be divided to the payer; the parts add up exactly")
    void equalSplit() {
        Map<Long, Long> parts = DebtCalculator.splitEqually(100_000, List.of(1L, 2L, 3L), 3L);
        assertThat(parts).containsExactly(Map.entry(1L, 33_333L), Map.entry(2L, 33_333L), Map.entry(3L, 33_334L));
        assertThat(parts.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(100_000);

        // The payer does not share the expense: the remainder goes to the first person.
        assertThat(DebtCalculator.splitEqually(100, List.of(5L, 6L, 7L), 9L))
                .containsExactly(Map.entry(5L, 34L), Map.entry(6L, 33L), Map.entry(7L, 33L));
    }

    @Test
    @DisplayName("UC098, GBR-23: balance = paid - shares + payments sent - payments received; balances add up to 0")
    void balances() {
        // An pays 300k for An, Bình, Chi; Bình pays 90k for Bình and Chi.
        List<ExpenseLine> expenses = List.of(
                new ExpenseLine(1L, 300_000, Map.of(1L, 100_000L, 2L, 100_000L, 3L, 100_000L)),
                new ExpenseLine(2L, 90_000, Map.of(2L, 45_000L, 3L, 45_000L)));
        // Chi already gave An 50k (confirmed).
        Map<Long, Totals> totals = DebtCalculator.totals(expenses, List.of(new PaymentLine(3L, 1L, 50_000)));

        assertThat(totals.get(1L).balance()).isEqualTo(300_000 - 100_000 - 50_000);   // gets back 150k
        assertThat(totals.get(2L).balance()).isEqualTo(90_000 - 145_000);             // owes 55k
        assertThat(totals.get(3L).balance()).isEqualTo(-145_000 + 50_000);            // owes 95k
        assertThat(totals.values().stream().mapToLong(Totals::balance).sum()).isZero();
    }

    @Test
    @DisplayName("UC098, GBR-23: biggest debtor pays biggest creditor")
    void transfers() {
        Map<Long, Long> balances = new LinkedHashMap<>();
        balances.put(1L, 150_000L);
        balances.put(2L, -55_000L);
        balances.put(3L, -95_000L);

        assertThat(DebtCalculator.transfers(balances)).containsExactly(
                new Transfer(3L, 1L, 95_000), new Transfer(2L, 1L, 55_000));
    }

    @Test
    @DisplayName("every balance is 0: nothing to transfer (MSG103)")
    void settled() {
        assertThat(DebtCalculator.transfers(Map.of(1L, 0L, 2L, 0L))).isEmpty();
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

            List<Transfer> transfers = DebtCalculator.transfers(balances);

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
