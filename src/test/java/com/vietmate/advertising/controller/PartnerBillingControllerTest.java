package com.vietmate.advertising.controller;

import com.vietmate.advertising.entity.AdEnums.PaymentStatus;
import com.vietmate.advertising.entity.AdEnums.Placement;
import com.vietmate.advertising.entity.AdEnums.StatementStatus;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerBillingService;
import com.vietmate.advertising.service.PartnerBillingService.PaymentRow;
import com.vietmate.advertising.service.PartnerBillingService.StatementRow;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** W11-4.4: SCR-50 page (UC141, UC143) and the payment form (UC142). */
@SpringBootTest
@AutoConfigureMockMvc
class PartnerBillingControllerTest {

    private static final RequestPostProcessor AN = user("an@vm.vn").roles("TRAVELER");
    private static final LocalDateTime START = LocalDateTime.of(2026, 10, 1, 9, 0);

    @Autowired MockMvc mockMvc;
    @MockitoBean PartnerBillingService service;
    @MockitoBean CurrentUserService currentUser;

    @BeforeEach
    void setUp() {
        when(currentUser.requireUserId(anyString())).thenReturn(5L);
    }

    @Test
    @DisplayName("GET /partner/statements shows the statements, the pay form of a payable one and the history")
    void page() throws Exception {
        when(service.statements(5L)).thenReturn(List.of(
                new StatementRow(12L, 7L, "Homestay Phố Núi", Placement.LEFT, 2, START, START.plusDays(30),
                        BigDecimal.valueOf(300_000), 45, BigDecimal.valueOf(90_000), BigDecimal.valueOf(390_000),
                        START.plusDays(37), StatementStatus.UNPAID, null, true, false),
                new StatementRow(13L, 7L, "Homestay Phố Núi", Placement.LEFT, 3, START.plusDays(30), START.plusDays(60),
                        BigDecimal.valueOf(300_000), 3, BigDecimal.ZERO, BigDecimal.valueOf(300_000),
                        null, StatementStatus.OPEN, null, false, false)));
        when(service.payments(5L)).thenReturn(List.of(new PaymentRow(60L, 11L, "Homestay Phố Núi", 1,
                BigDecimal.valueOf(300_000), BigDecimal.valueOf(390_000), "VCB-9", START, START, PaymentStatus.REJECTED,
                "Số tiền không khớp bảng kê", true)));

        mockMvc.perform(get("/partner/statements").with(AN))
                .andExpect(status().isOk())
                .andExpect(view().name("advertising/statements"))
                .andExpect(content().string(containsString("390.000 đ")))
                .andExpect(content().string(containsString("/partner/statements/12/payments")))
                .andExpect(content().string(containsString("tạm tính")))
                .andExpect(content().string(containsString("Số tiền không khớp bảng kê")))
                .andExpect(content().string(containsString("/partner/payments/60/receipt")));
    }

    @Test
    @DisplayName("a non-partner is sent to /partner")
    void notPartner() throws Exception {
        when(service.statements(5L)).thenThrow(new AdRuleException("Bạn chưa đăng ký làm đối tác."));
        mockMvc.perform(get("/partner/statements").with(AN))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/partner"));
    }

    @Test
    @DisplayName("POST a valid payment calls the service and goes back to the history")
    void submit() throws Exception {
        mockMvc.perform(post("/partner/statements/12/payments").with(csrf()).with(AN)
                        .param("amount", "390000").param("bankReference", "VCB-1").param("transferredOn", "2026-11-18"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/partner/statements#payments"));
        verify(service).submitPayment(eq(5L), eq(12L), any(), any());
    }

    @Test
    @DisplayName("POST without a bank code is refused before the service; a rule error comes back as a message")
    void submitRefused() throws Exception {
        mockMvc.perform(post("/partner/statements/12/payments").with(csrf()).with(AN)
                        .param("amount", "390000").param("bankReference", " ").param("transferredOn", "2026-11-18"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", "Hãy nhập mã giao dịch ngân hàng."));
        verify(service, never()).submitPayment(any(), any(), any(), any());

        when(service.submitPayment(eq(5L), eq(12L), any(), any())).thenThrow(new AdRuleException("Mã giao dịch này đã được báo trước đó."));
        mockMvc.perform(post("/partner/statements/12/payments").with(csrf()).with(AN)
                        .param("amount", "390000").param("bankReference", "VCB-1").param("transferredOn", "2026-11-18"))
                .andExpect(flash().attribute("errorMessage", "Mã giao dịch này đã được báo trước đó."));
    }
}
