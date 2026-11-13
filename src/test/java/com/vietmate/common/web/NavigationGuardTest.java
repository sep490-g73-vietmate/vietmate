package com.vietmate.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Guest-only pages, developer pages and pages that are not built yet. */
@SpringBootTest
@AutoConfigureMockMvc
class NavigationGuardTest {

    @Autowired MockMvc mockMvc;

    @Test
    void guestSeesTheLandingAndSignInPages() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/sign-in")).andExpect(status().isOk());
        mockMvc.perform(get("/register")).andExpect(status().isOk());
    }

    @Test
    void signedInTravelerKeepsTheLandingPageAsHome() throws Exception {
        mockMvc.perform(get("/").with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk());
        for (String page : new String[] {"/sign-in", "/register", "/forgot-password"}) {
            mockMvc.perform(get(page).with(user("binh.tran@gmail.com").roles("TRAVELER")))
                    .andExpect(redirectedUrl("/"));
        }
    }

    @Test
    void signedInAdminIsSentToTheAdminPages() throws Exception {
        mockMvc.perform(get("/").with(user("admin@vietmate.vn").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin"));
        mockMvc.perform(get("/dashboard").with(user("admin@vietmate.vn").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin"));
    }

    @Test
    void developerPagesAreForTheAdminOnly() throws Exception {
        mockMvc.perform(get("/dev/screens")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/dev/screens").with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/dev/screens").with(user("admin@vietmate.vn").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void recommendedTripsLeadToThePublicTripsUntilBuilt() throws Exception {
        mockMvc.perform(get("/recommended-trips")).andExpect(redirectedUrl("/discover"));
    }
}
