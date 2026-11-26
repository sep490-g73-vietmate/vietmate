package com.vietmate.expense.entity;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Editing the people of an expense keeps the share row of everyone who stays (DEF-49). */
class ExpenseReplaceSharesTest {

    @Test
    void personWhoStaysKeepsTheSameShareRowWithTheNewAmount() {
        Expense e = new Expense();
        e.replaceShares(List.of(new ExpenseShare(1L, new BigDecimal("100000")),
                new ExpenseShare(2L, new BigDecimal("100000")), new ExpenseShare(3L, new BigDecimal("100000"))));
        ExpenseShare keptRow = e.getShares().get(1);

        e.replaceShares(List.of(new ExpenseShare(2L, new BigDecimal("180000")),
                new ExpenseShare(4L, new BigDecimal("180000"))));

        assertThat(e.getShares()).extracting(ExpenseShare::getUserId).containsExactly(2L, 4L);
        assertThat(e.getShares().get(0)).isSameAs(keptRow);
        assertThat(keptRow.getShareAmount()).isEqualByComparingTo("180000");
        assertThat(e.getShares().get(1).getExpense()).isSameAs(e);
    }
}
