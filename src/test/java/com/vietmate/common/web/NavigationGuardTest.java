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
    void guestBrowsingPublicPagesForgetsTheOldSavedPage() throws Exception {   // DEF-35
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(get("/account/profile").session(session)).andExpect(status().is3xxRedirection());
        org.assertj.core.api.Assertions.assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNotNull();
        mockMvc.perform(get("/discover").session(session)).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNull();
    }

    @Test
    void accountPagesKeepTheSavedPageForTheInvitationFlow() throws Exception {   // DEF-35
        org.springframework.mock.web.MockHttpSession session = new org.springframework.mock.web.MockHttpSession();
        mockMvc.perform(get("/invitations/abc").session(session)).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/sign-in").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/register").session(session)).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNotNull();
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
