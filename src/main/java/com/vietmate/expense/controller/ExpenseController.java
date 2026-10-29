package com.vietmate.expense.controller;

import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.entity.ExpenseCategory;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * SCR-31 Expenses & Debts (FE-06). Owner: Tỉnh.
 * Members see the book and settle their debts; only the Trip Owner records expenses (GBR-02, GBR-23).
 */
@Controller
@RequestMapping("/trips/{tripId}/group/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final CurrentUserService currentUserService;

    public ExpenseController(ExpenseService expenseService, CurrentUserService currentUserService) {
        this.expenseService = expenseService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String expenses(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!model.containsAttribute("form")) {
            ExpenseForm form = new ExpenseForm();
            form.setExpenseDate(LocalDate.now());
            form.setPayerId(userId);
            model.addAttribute("form", form);
        }
        return page(tripId, userId, model);
    }

    @PostMapping
    public String add(@PathVariable Long tripId, @Valid @ModelAttribute("form") ExpenseForm form, BindingResult result,
                      Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                expenseService.add(tripId, userId, form);
                ra.addFlashAttribute("successMessage", "Đã thêm khoản chi.");
                return redirect(tripId);
            } catch (ExpenseRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        model.addAttribute("openForm", true);
        return page(tripId, userId, model);
    }

    @GetMapping("/{expenseId}/edit")
    public String editForm(@PathVariable Long tripId, @PathVariable Long expenseId, Authentication auth,
                           Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            model.addAttribute("form", expenseService.editForm(tripId, expenseId, userId));
        } catch (ExpenseRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return redirect(tripId);
        }
        return editPage(tripId, expenseId, userId, model);
    }

    @PostMapping("/{expenseId}/edit")
    public String update(@PathVariable Long tripId, @PathVariable Long expenseId,
                         @Valid @ModelAttribute("form") ExpenseForm form, BindingResult result,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                expenseService.update(tripId, expenseId, userId, form);
                ra.addFlashAttribute("successMessage", "Đã lưu khoản chi.");
                return redirect(tripId);
            } catch (ExpenseRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return editPage(tripId, expenseId, userId, model);
    }

    @PostMapping("/{expenseId}/delete")
    public String delete(@PathVariable Long tripId, @PathVariable Long expenseId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã xóa khoản chi.", () -> expenseService.delete(tripId, expenseId, userId));
    }

    @PostMapping("/payments")
    public String pay(@PathVariable Long tripId, @RequestParam Long payeeId, @RequestParam BigDecimal amount,
                      Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã ghi nhận thanh toán. Khoản này được tính sau khi người nhận xác nhận.",
                () -> expenseService.recordPayment(tripId, userId, payeeId, amount));
    }

    @PostMapping("/payments/received")
    public String received(@PathVariable Long tripId, @RequestParam Long payerId, @RequestParam BigDecimal amount,
                           Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã xác nhận bạn nhận được tiền.",
                () -> expenseService.recordReceived(tripId, userId, payerId, amount));
    }

    @PostMapping("/payments/{paymentId}/confirm")
    public String confirm(@PathVariable Long tripId, @PathVariable Long paymentId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã xác nhận nhận tiền.", () -> expenseService.confirmPayment(tripId, paymentId, userId));
    }

    @PostMapping("/payments/{paymentId}/cancel")
    public String cancel(@PathVariable Long tripId, @PathVariable Long paymentId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã hủy khoản thanh toán.", () -> expenseService.cancelPayment(tripId, paymentId, userId));
    }

    private String page(Long tripId, Long userId, Model model) {
        model.addAttribute("book", expenseService.overview(tripId, userId));
        model.addAttribute("categories", ExpenseCategory.values());
        return "expense/expense-book";
    }

    private String editPage(Long tripId, Long expenseId, Long userId, Model model) {
        model.addAttribute("book", expenseService.overview(tripId, userId));
        model.addAttribute("categories", ExpenseCategory.values());
        model.addAttribute("expenseId", expenseId);
        return "expense/expense-edit";
    }

    private static String redirect(Long tripId) {
        return "redirect:/trips/" + tripId + "/group/expenses";
    }

    private static String run(Long tripId, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", success);
        } catch (ExpenseRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return redirect(tripId);
    }
}
