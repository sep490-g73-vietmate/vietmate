package com.vietmate.expense.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure money arithmetic of the expense book (GBR-23, R4 II.8.1): no repository, no clock, whole đồng only.
 * <pre>
 *   balance = paid for the group - own shares + CONFIRMED settlements sent - CONFIRMED settlements received
 * </pre>
 * Positive = gets money back, negative = owes. PENDING settlements do not change any balance. The balances of a trip
 * always add up to 0. (GBR-23 in R3 writes "- sent + received", which would make a debtor who pays owe more; the
 * signs here are the ones its example needs: Chi at -700.000 who sends 700.000 ends at 0.)
 */
public final class DebtCalculator {

    private DebtCalculator() {
    }

    /** What one member paid and carries; used to show the balance table. */
    public record Totals(long paid, long owed, long sent, long received) {
        public long balance() {
            return paid - owed + sent - received;
        }
    }

    /** A suggested transfer: {@code from} gives {@code amount} to {@code to}. */
    public record Transfer(Long from, Long to, long amount) {
    }

    /** An expense reduced to what the arithmetic needs. */
    public record ExpenseLine(Long payerId, long amount, Map<Long, Long> shares) {
    }

    /** A confirmed payment from {@code payerId} to {@code payeeId}. */
    public record PaymentLine(Long payerId, Long payeeId, long amount) {
    }

    /**
     * Splits an amount equally (DR-23): everybody gets the same whole-đồng part and the đồng that cannot be
     * divided go to the payer, so the shares always add up to the amount exactly. When the payer does not share
     * the expense, the remainder goes to the first person of the list.
     */
    public static Map<Long, Long> splitEqually(long amount, List<Long> people, Long payerId) {
        if (people.isEmpty()) {
            throw new IllegalArgumentException("Nobody to split between");
        }
        long base = amount / people.size();
        long rest = amount % people.size();
        Long takesRest = people.contains(payerId) ? payerId : people.get(0);
        Map<Long, Long> shares = new LinkedHashMap<>();
        for (Long person : people) {
            shares.put(person, base + (person.equals(takesRest) ? rest : 0));
        }
        return shares;
    }

    /** Totals per member, in member id order; everybody who appears in an expense or a payment is included. */
    public static Map<Long, Totals> totals(List<ExpenseLine> expenses, List<PaymentLine> confirmedPayments) {
        Map<Long, long[]> acc = new TreeMap<>();
        for (ExpenseLine e : expenses) {
            acc.computeIfAbsent(e.payerId(), k -> new long[4])[0] += e.amount();
            e.shares().forEach((user, part) -> acc.computeIfAbsent(user, k -> new long[4])[1] += part);
        }
        for (PaymentLine p : confirmedPayments) {
            acc.computeIfAbsent(p.payerId(), k -> new long[4])[2] += p.amount();
            acc.computeIfAbsent(p.payeeId(), k -> new long[4])[3] += p.amount();
        }
        Map<Long, Totals> result = new LinkedHashMap<>();
        acc.forEach((user, v) -> result.put(user, new Totals(v[0], v[1], v[2], v[3])));
        return result;
    }

    /**
     * Suggested transfers that bring every balance to 0: the member who owes the most pays the member who
     * gets back the most, again and again. Each step settles at least one member, so there are at most n - 1.
     */
    public static List<Transfer> transfers(Map<Long, Long> balances) {
        List<long[]> debtors = new ArrayList<>();   // {userId, amount owed}
        List<long[]> creditors = new ArrayList<>(); // {userId, amount to get back}
        balances.forEach((user, b) -> {
            if (b < 0) {
                debtors.add(new long[]{user, -b});
            } else if (b > 0) {
                creditors.add(new long[]{user, b});
            }
        });
        Comparator<long[]> largestFirst = Comparator.<long[]>comparingLong(x -> -x[1]).thenComparingLong(x -> x[0]);
        List<Transfer> result = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            debtors.sort(largestFirst);
            creditors.sort(largestFirst);
            long[] d = debtors.get(0);
            long[] c = creditors.get(0);
            long amount = Math.min(d[1], c[1]);
            result.add(new Transfer(d[0], c[0], amount));
            d[1] -= amount;
            c[1] -= amount;
            if (d[1] == 0) {
                debtors.remove(0);
            }
            if (c[1] == 0) {
                creditors.remove(0);
            }
        }
        return result;
    }
}
