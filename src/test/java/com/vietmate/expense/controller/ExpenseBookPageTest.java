package com.vietmate.expense.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.expense.dto.ExpenseFilter;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.service.ExpenseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SCR-58 entry on the expense page: the Trip Owner sees the "Chốt sổ đợt n" button with the MSG126 confirmation (UC165). */
@SpringBootTest
@AutoConfigureMockMvc
class ExpenseBookPageTest {

    private static final String EMAIL = "binh@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean CurrentUserService currentUserService;
    @MockitoBean ExpenseService expenseService;

    private ExpenseOverview overview(boolean owner, int openCount) {
        return overview(owner, openCount, null, false);
    }

    private ExpenseOverview overview(boolean owner, int openCount, LocalDate finalUntil, boolean locked) {
        return new ExpenseOverview(2L, "Hà Giang", 2L, owner, owner && !locked, !locked, finalUntil, locked, 300_000, Map.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), 0, true, openCount, 300_000, openCount, 1,
                new ExpenseOverview.Paging(ExpenseFilter.none(), 1, 1, openCount, 300_000), false);
    }

    @Test
    void ownerSeesTheCloseFormWithTheConfirmation() throws Exception {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(2L);
        when(expenseService.overview(eq(2L), eq(2L), any(ExpenseFilter.class))).thenReturn(overview(true, 2));

        mockMvc.perform(get("/trips/2/group/expenses").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("✔ Chốt sổ đợt 2")))
                .andExpect(content().string(containsString("Chốt đợt 2? 2 khoản chi")));
    }

    @Test
    void memberDoesNotSeeTheCloseForm() throws Exception {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(2L);
        when(expenseService.overview(eq(2L), eq(2L), any(ExpenseFilter.class))).thenReturn(overview(false, 2));

        mockMvc.perform(get("/trips/2/group/expenses").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"add\"")))          // UC114: every member records expenses
                .andExpect(content().string(not(containsString("/group/expenses/close"))));
    }

    @Test
    void ownerOfAnEndedTripCanStillCloseTheFinalRound() throws Exception {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(2L);
        when(expenseService.overview(eq(2L), eq(2L), any(ExpenseFilter.class)))
                .thenReturn(overview(true, 2, LocalDate.of(2026, 12, 17), false));

        mockMvc.perform(get("/trips/2/group/expenses").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("chốt sổ lần cuối")))
                .andExpect(content().string(containsString("17/12")))
                .andExpect(content().string(containsString("✔ Chốt sổ đợt 2")));
    }

    @Test
    void lockedBookShowsNoCloseFormAndNoReportButton() throws Exception {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(2L);
        when(expenseService.overview(eq(2L), eq(2L), any(ExpenseFilter.class))).thenReturn(overview(true, 2, null, true));

        mockMvc.perform(get("/trips/2/group/expenses").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("sổ chi tiêu đã khóa")))
                .andExpect(content().string(not(containsString("id=\"add\""))))
                .andExpect(content().string(not(containsString("/group/expenses/close"))));
    }
}
