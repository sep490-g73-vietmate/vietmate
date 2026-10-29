package com.vietmate.common.config;

import com.vietmate.discovery.service.PublicTripService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Page;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Task 2.1 (guest pages, health check, session 30 minutes) and task 2.2 (error pages). */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean PublicTripService publicTripService;
    @Value("${server.servlet.session.timeout}") Duration sessionTimeout;

    @Test
    void guestsBrowsePublicTrips() throws Exception {
        when(publicTripService.search(any(), anyInt(), isNull())).thenReturn(Page.empty());

        mockMvc.perform(get("/discover")).andExpect(status().isOk()).andExpect(content().string(containsString("Khám phá chuyến đi")));
        mockMvc.perform(get("/trips/explore")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/discover"));
    }

    @Test
    void guestsMustSignInToJoinOrKeepFavourites() throws Exception {
        mockMvc.perform(get("/favorites")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/sign-in"));
        mockMvc.perform(post("/discover/3/join").with(csrf())).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
        mockMvc.perform(get("/discover/compare").param("ids", "1", "2")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/settings")).andExpect(status().is3xxRedirection());
    }

    @Test
    void healthCheckIsPublicButOtherActuatorEndpointsAreNot() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/info").with(user("an@gmail.com"))).andExpect(status().isForbidden());
    }

    @Test
    void adminPagesNeedTheAdminRole() throws Exception {
        mockMvc.perform(get("/admin").with(user("an@gmail.com").roles("TRAVELER"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin")).andExpect(status().is3xxRedirection());
    }

    @Test
    void unknownPagesShowTheFriendly404() throws Exception {
        mockMvc.perform(get("/khong-ton-tai").with(user("an@gmail.com")).accept("text/html"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Không tìm thấy trang")));
        mockMvc.perform(get("/users/abc").with(user("an@gmail.com")).accept("text/html")).andExpect(status().isNotFound());
    }

    @Test
    void sessionsLastThirtyMinutes() {
        assertThat(sessionTimeout).isEqualTo(Duration.ofMinutes(30));
    }
}
