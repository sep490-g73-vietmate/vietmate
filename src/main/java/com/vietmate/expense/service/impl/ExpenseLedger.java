package com.vietmate.expense.service.impl;

import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.entity.Expense;
import com.vietmate.expense.entity.ExpenseShare;
import com.vietmate.expense.entity.PaymentStatus;
import com.vietmate.expense.entity.Settlement;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.service.DebtCalculator;
import com.vietmate.expense.service.DebtCalculator.ExpenseLine;
import com.vietmate.expense.service.DebtCalculator.PaymentLine;
import com.vietmate.expense.service.DebtCalculator.Totals;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Reads a trip's expenses and settlements and hands them to {@link DebtCalculator}; shared by the two services. */
@Component
public class ExpenseLedger {

    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;

    public ExpenseLedger(ExpenseRepository expenseRepository, SettlementRepository settlementRepository) {
        this.expenseRepository = expenseRepository;
        this.settlementRepository = settlementRepository;
    }

    /** Balance per person (GBR-23): only CONFIRMED settlements count. */
    public Map<Long, Long> balances(Long tripId) {
        return balances(expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId),
                settlementRepository.findByTripIdOrderBySentAtDesc(tripId));
    }

    public static Map<Long, Long> balances(List<Expense> expenses, List<Settlement> settlements) {
        Map<Long, Long> result = new LinkedHashMap<>();
        totals(expenses, settlements).forEach((user, t) -> result.put(user, t.balance()));
        return result;
    }

    public static Map<Long, Totals> totals(List<Expense> expenses, List<Settlement> settlements) {
        List<ExpenseLine> lines = expenses.stream().map(e -> new ExpenseLine(e.getPayerId(), e.getAmount().longValueExact(),
                e.getShares().stream().collect(Collectors.toMap(ExpenseShare::getUserId,
                        s -> s.getShareAmount().longValueExact(), Long::sum, LinkedHashMap::new)))).toList();
        List<PaymentLine> confirmed = settlements.stream().filter(p -> p.getStatus() == PaymentStatus.CONFIRMED)
                .map(p -> new PaymentLine(p.getDebtorId(), p.getCreditorId(), p.getAmount().longValueExact())).toList();
        return DebtCalculator.totals(lines, confirmed);
    }

    /** One line of the expense list; {@code names} maps user id to full name, {@code canEdit} see {@link ExpenseOverview.Row}. */
    public static ExpenseOverview.Row row(Expense e, Map<Long, String> names, boolean locked, boolean canEdit) {
        List<ExpenseOverview.Part> parts = e.getShares().stream()
                .map(s -> new ExpenseOverview.Part(s.getUserId(), name(names, s.getUserId()), s.getShareAmount().longValueExact()))
                .toList();
        return new ExpenseOverview.Row(e.getId(), e.getDescription(), e.getAmount().longValueExact(), e.getCategory(),
                e.getSplitType(), e.getExpenseDate(), e.getPayerId(), name(names, e.getPayerId()), parts, locked,
                e.getCreatedBy(), e.getCreatedBy() == null ? null : name(names, e.getCreatedBy()), canEdit);
    }

    public static String name(Map<Long, String> names, Long userId) {
        return names.getOrDefault(userId, "Người dùng #" + userId);
    }
}
