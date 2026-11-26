package com.vietmate.advertising.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** SCR-51 – SCR-54, SCR-56 and UC150 render from the real tables; only an Admin can open them; click links are public. */
@SpringBootTest
@AutoConfigureMockMvc
class AdvertisingPagesTest {

    @Autowired MockMvc mockMvc;

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return user("admin@vietmate.vn").roles("ADMIN");
    }

    @Test
    void everyAdminPageRenders() throws Exception {
        for (String page : new String[] {"/admin/advertising/banners", "/admin/advertising/top-ups", "/admin/advertising/campaigns",
                "/admin/advertising/partners", "/admin/advertising/disputes", "/admin/advertising/prices", "/admin/revenue",
                "/admin/revenue?months=12", "/admin/analytics", "/admin?days=90", "/admin/advertising/partners/1"}) {
            mockMvc.perform(get(page).with(admin())).andExpect(status().isOk());
        }
    }

    @Test
    void revenuePageShowsTheThreeFigures() throws Exception {
        mockMvc.perform(get("/admin/revenue").with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Doanh thu ghi nhận")))
                .andExpect(content().string(containsString("Tiền nạp đã nhận")))
                .andExpect(content().string(containsString("Số dư đang giữ")));
    }

    @Test
    void csvIsAnExcelReadableDownload() throws Exception {
        byte[] body = mockMvc.perform(get("/admin/revenue/export.csv?months=3").with(admin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("doanh-thu-quang-cao.csv")))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(body, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿Tháng,");
        assertThat(text.split("\r\n")).hasSize(4);
    }

    @Test
    void aTravelerAndAGuestCannotOpenThem() throws Exception {
        for (String page : new String[] {"/admin/revenue", "/admin/revenue/export.csv", "/admin/advertising/banners", "/admin/advertising/top-ups",
                "/admin/advertising/partners/1/licence"}) {
            mockMvc.perform(get(page).with(user("a@b.vn").roles("TRAVELER"))).andExpect(status().isForbidden());
            mockMvc.perform(get(page)).andExpect(status().is3xxRedirection());
        }
        mockMvc.perform(post("/admin/advertising/banners/1/approve").with(user("a@b.vn").roles("TRAVELER")).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/advertising/partners/1/approve").with(user("a@b.vn").roles("TRAVELER")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aBrokenClickLinkSendsAGuestHome() throws Exception {
        mockMvc.perform(get("/ads/click/not-a-token").header("User-Agent", "Mozilla/5.0"))
                .andExpect(status().isFound()).andExpect(header().string("Location", "/"));
    }
}
