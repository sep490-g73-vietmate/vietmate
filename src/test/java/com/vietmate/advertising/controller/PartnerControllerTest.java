package com.vietmate.advertising.controller;

import com.vietmate.advertising.entity.AdEnums.BusinessType;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerProfileService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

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

/** W11-4.1: SCR-47 pages (UC133, UC134) and the prices page (UC135). */
@SpringBootTest
@AutoConfigureMockMvc
class PartnerControllerTest {

    private static final org.springframework.test.web.servlet.request.RequestPostProcessor AN =
            user("an@vm.vn").roles("TRAVELER");

    @Autowired MockMvc mockMvc;
    @MockitoBean PartnerProfileService service;
    @MockitoBean CurrentUserService currentUser;

    @BeforeEach
    void setUp() {
        when(currentUser.requireUserId(anyString())).thenReturn(5L);
    }

    @Test
    @DisplayName("GET /partner without a profile shows the register form")
    void registerForm() throws Exception {
        when(service.profile(5L)).thenReturn(Optional.empty());
        mockMvc.perform(get("/partner").with(AN))
                .andExpect(status().isOk())
                .andExpect(view().name("advertising/partner-profile"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Đăng ký đối tác")));
    }

    @Test
    @DisplayName("POST /partner with valid fields registers and goes back to the profile")
    void register() throws Exception {
        when(service.profile(5L)).thenReturn(Optional.empty());
        mockMvc.perform(post("/partner").with(csrf()).with(AN)
                        .param("businessName", "Bếp Nhà Mây").param("businessType", "RESTAURANT")
                        .param("phoneNumber", "0912345678").param("contactEmail", "a@b.vn"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/partner"));
        verify(service).register(eq(5L), any());
    }

    @Test
    @DisplayName("POST /partner with an empty name or a bad e-mail shows the form again and saves nothing")
    void registerInvalid() throws Exception {
        when(service.profile(5L)).thenReturn(Optional.empty());
        mockMvc.perform(post("/partner").with(csrf()).with(AN)
                        .param("businessName", "").param("businessType", "RESTAURANT")
                        .param("phoneNumber", "0912345678").param("contactEmail", "not-an-email"))
                .andExpect(status().isOk())
                .andExpect(view().name("advertising/partner-profile"))
                .andExpect(model().attributeHasFieldErrors("form", "businessName", "contactEmail"));
        verify(service, never()).register(any(), any());
    }

    @Test
    @DisplayName("GET /partner with a profile shows it filled for editing (UC134)")
    void editForm() throws Exception {
        Partner p = new Partner();
        p.setUserId(5L);
        p.setBusinessName("Homestay Phố Núi");
        p.setBusinessType(BusinessType.HOTEL);
        p.setPhoneNumber("0912345678");
        p.setContactEmail("a@phonui.vn");
        when(service.profile(5L)).thenReturn(Optional.of(p));
        mockMvc.perform(get("/partner").with(AN))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Homestay Phố Núi")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Lưu hồ sơ")));
    }

    @Test
    @DisplayName("GET /partner/prices: partner sees the page; a non-partner is sent to /partner")
    void prices() throws Exception {
        when(service.prices(5L)).thenReturn(new PartnerProfileService.Prices(LocalDate.of(2026, 11, 19), List.of(), List.of(), List.of()));
        mockMvc.perform(get("/partner/prices").with(AN))
                .andExpect(status().isOk())
                .andExpect(view().name("advertising/partner-prices"));

        when(service.prices(5L)).thenThrow(new AdRuleException("Bạn chưa đăng ký làm đối tác."));
        mockMvc.perform(get("/partner/prices").with(AN))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/partner"));
    }
}
