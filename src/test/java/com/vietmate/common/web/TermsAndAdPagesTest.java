package com.vietmate.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Supervisor's comments 26/11: terms pages linked from the consent boxes; ads only from the Discover pages on. */
@SpringBootTest
@AutoConfigureMockMvc
class TermsAndAdPagesTest {

    @Autowired MockMvc mockMvc;

    @Test
    void guestReadsTheTermsPages() throws Exception {
        mockMvc.perform(get("/terms")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Điều khoản sử dụng VietMate")))
                .andExpect(content().string(containsString("chưa gồm chi phí đi lại / di chuyển")));
        mockMvc.perform(get("/partner-terms")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Điều khoản đối tác quảng cáo")));
    }

    @Test
    void registerConsentLinksToTheTermsPage() throws Exception {
        mockMvc.perform(get("/register")).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/terms\"")));
    }

    @Test
    void homeSignInAndRegisterPagesShowNoBanner() throws Exception {
        for (String page : new String[] {"/", "/sign-in", "/register"}) {
            mockMvc.perform(get(page)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("class=\"adrails\""))));
        }
    }
}
