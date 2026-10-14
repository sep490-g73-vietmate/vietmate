package com.vietmate.expense.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the expense module (SCR-31). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class ExpenseController {

    /** SCR-31 Expenses & Debts – UC61, UC62, UC63, UC64. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/group/expenses")
    public String expenses(@PathVariable Long tripId) {
        return "expense/expenses";
    }
}
