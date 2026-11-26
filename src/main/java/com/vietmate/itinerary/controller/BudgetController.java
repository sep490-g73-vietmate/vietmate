package com.vietmate.itinerary.controller;

import com.vietmate.expense.service.ExpenseService;
import com.vietmate.itinerary.entity.BudgetCategory;
import com.vietmate.itinerary.service.BudgetService;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** SCR-13 Trip Budget: UC102 Set Budget per Category, planned vs actual per category (UC097). Owner: Bắc. */
@Controller
public class BudgetController {

    private final BudgetService budgets;
    private final ExpenseService expenses;
    private final CurrentUserService currentUser;

    public BudgetController(BudgetService budgets, ExpenseService expenses, CurrentUserService currentUser) {
        this.budgets = budgets;
        this.expenses = expenses;
        this.currentUser = currentUser;
    }

    @GetMapping("/trips/{tripId}/budget")
    public String view(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUser.requireUserId(auth.getName());
        model.addAttribute("b", budgets.view(tripId, userId, actual(tripId, userId)));
        model.addAttribute("categories", BudgetCategory.values());
        return "itinerary/trip-budget";
    }

    @PostMapping("/trips/{tripId}/budget")
    public String save(@PathVariable Long tripId, @RequestParam Map<String, String> params, Authentication auth,
                       RedirectAttributes ra) {
        Long userId = currentUser.requireUserId(auth.getName());
        Map<BudgetCategory, String> amounts = new EnumMap<>(BudgetCategory.class);
        for (BudgetCategory c : BudgetCategory.values()) {
            amounts.put(c, params.get(c.name()));
        }
        try {
            budgets.save(tripId, userId, amounts);
            ra.addFlashAttribute("successMessage", "Đã lưu ngân sách theo hạng mục.");
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trips/" + tripId + "/budget";
    }

    /** Actual spending per category from the expense module; empty when the group has no expense yet. */
    private Map<String, Long> actual(Long tripId, Long userId) {
        Map<String, Long> out = new HashMap<>();
        expenses.overview(tripId, userId).byCategory().forEach((k, v) -> out.put(k.name(), v == null ? 0L : v));
        return out;
    }
}
