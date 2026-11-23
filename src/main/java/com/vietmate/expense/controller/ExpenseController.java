package com.vietmate.expense.controller;

import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.entity.ExpenseCategory;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseMessages;
import com.vietmate.expense.service.ExpenseService;
import com.vietmate.expense.service.SettlementService;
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
 * SCR-31 Expenses & Debts: UC097, UC114 – UC116 (expenses) and UC098 – UC100 (settling up). Owner: Tỉnh.
 * Members see the book and settle their debts; only the Trip Owner records expenses (GBR-02, GBR-23).
 */
@Controller
@RequestMapping("/trips/{tripId}/group/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final SettlementService settlementService;
    private final CurrentUserService currentUserService;

    public ExpenseController(ExpenseService expenseService, SettlementService settlementService,
                             CurrentUserService currentUserService) {
        this.expenseService = expenseService;
        this.settlementService = settlementService;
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
                ra.addFlashAttribute("successMessage", ExpenseMessages.MSG05_SAVED);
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
                ra.addFlashAttribute("successMessage", ExpenseMessages.MSG05_SAVED);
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
        return run(tripId, ra, ExpenseMessages.MSG06_DELETED, () -> expenseService.delete(tripId, expenseId, userId));
    }

    /** UC099: the debtor says they sent the money (MSG09 asked on the page, MSG104 after). */
    @PostMapping("/payments")
    public String sent(@PathVariable Long tripId, @RequestParam Long payeeId, @RequestParam BigDecimal amount,
                       Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            String creditor = settlementService.markSent(tripId, userId, payeeId, amount);
            ra.addFlashAttribute("successMessage", ExpenseMessages.msg104Sent(creditor, amount.longValue()));
        } catch (ExpenseRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());   // MSG92
        }
        return redirect(tripId);
    }

    /** UC100: the creditor confirms (MSG105, or MSG103 when nobody owes anything any more). */
    @PostMapping("/payments/{paymentId}/confirm")
    public String confirm(@PathVariable Long tripId, @PathVariable Long paymentId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            boolean settled = settlementService.confirmReceived(tripId, paymentId, userId);
            ra.addFlashAttribute("successMessage", settled ? ExpenseMessages.MSG103_SETTLED : ExpenseMessages.MSG105_CONFIRMED);
        } catch (ExpenseRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return redirect(tripId);
    }

    /** UC100 alternative flow "Chưa nhận được": the PENDING settlement is deleted and the debtor told. */
    @PostMapping("/payments/{paymentId}/not-received")
    public String notReceived(@PathVariable Long tripId, @PathVariable Long paymentId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, ExpenseMessages.NOT_RECEIVED, () -> settlementService.notReceived(tripId, paymentId, userId));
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
