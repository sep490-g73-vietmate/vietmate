package com.vietmate.admin.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** SCR-38: the whole dashboard renders (KPI cards, status charts, waiting reports) from the database. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminDashboardPageTest {

    @Autowired MockMvc mockMvc;

    @Test
    void dashboardRendersEveryBlock() throws Exception {
        mockMvc.perform(get("/admin").with(user("admin@vietmate.vn").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tổng quan hệ thống")))
                .andExpect(content().string(containsString("Người dùng theo trạng thái")))
                .andExpect(content().string(containsString("Báo cáo chờ xử lý")));
    }
}
