package com.vietmate.expense.controller;

import com.vietmate.expense.dto.ExpenseFilter;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.entity.ExpenseCategory;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseMessages;
import com.vietmate.expense.service.ExpenseService;
import com.vietmate.expense.service.ExpenseSplitService;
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
 * SCR-31 Expenses & Debts: UC097, UC114 – UC116 (expenses), UC098 – UC100 (settling up), UC165 close a round, UC166 report a wrong expense; SCR-58 Lịch sử chia tiền: UC167. Owner: Tỉnh.
 * Every member records expenses and settles debts; an expense is changed by the member who recorded it or the Trip Owner,
 * and only the Trip Owner closes a round (BR-02, BR-23, BR-42, BR-43).
 */
@Controller
@RequestMapping("/trips/{tripId}/group/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final SettlementService settlementService;
    private final ExpenseSplitService splitService;
    private final CurrentUserService currentUserService;

    public ExpenseController(ExpenseService expenseService, SettlementService settlementService,
                             ExpenseSplitService splitService, CurrentUserService currentUserService) {
        this.expenseService = expenseService;
        this.splitService = splitService;
        this.settlementService = settlementService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String expenses(@PathVariable Long tripId,
                           @RequestParam(required = false) String category,
                           @RequestParam(required = false) Long payerId,
                           @RequestParam(required = false) Long memberId,
                           @RequestParam(required = false) String round,
                           @RequestParam(required = false) String q,
                           @RequestParam(defaultValue = "1") int page,
                           Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("filter", new ExpenseFilter(category(category), payerId, memberId,
                "open".equals(round) || "closed".equals(round) ? round : null, q, page));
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

    // ------------------------------------------------------------------ UC165 – UC167 (SCR-58)

    /** UC165: the Trip Owner closes the books of the open round (BR-42). */
    @PostMapping("/close")
    public String close(@PathVariable Long tripId, @RequestParam(required = false) String note,
                        Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            int roundNo = splitService.close(tripId, userId, note);
            ra.addFlashAttribute("successMessage", ExpenseMessages.msg127Closed(roundNo));
            return "redirect:/trips/" + tripId + "/group/expenses/splits";
        } catch (ExpenseRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return redirect(tripId);
        }
    }

    /** UC166: a member reports an open expense as wrong; the Trip Owner is told (MSG129). */
    @PostMapping("/{expenseId}/report")
    public String report(@PathVariable Long tripId, @PathVariable Long expenseId, @RequestParam(required = false) String reason,
                         Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, ExpenseMessages.MSG129_REPORTED,
                () -> splitService.reportWrong(tripId, expenseId, userId, reason));
    }

    /** UC167, SCR-58 Lịch sử chia tiền. */
    @GetMapping("/splits")
    public String splits(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("history", splitService.history(tripId, userId));
        return "expense/split-history";
    }

    /** UC167: one closed round. */
    @GetMapping("/splits/{splitId}")
    public String split(@PathVariable Long tripId, @PathVariable Long splitId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("history", splitService.history(tripId, userId));
        model.addAttribute("detail", splitService.detail(tripId, splitId, userId));
        return "expense/split-history";
    }

    private static ExpenseCategory category(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return ExpenseCategory.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String page(Long tripId, Long userId, Model model) {
        ExpenseFilter filter = model.containsAttribute("filter") ? (ExpenseFilter) model.getAttribute("filter") : ExpenseFilter.none();
        model.addAttribute("filter", filter);
        ExpenseOverview book = expenseService.overview(tripId, userId, filter);
        model.addAttribute("book", book);
        // MSG126: built here because Thymeleaf 3.1 does not allow static calls in data-* attributes
        model.addAttribute("closeConfirm", ExpenseMessages.msg126Confirm(book.roundCount() + 1, book.openCount(), book.openTotal()));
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
