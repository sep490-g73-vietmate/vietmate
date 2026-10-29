package com.vietmate.itinerary.controller;

import com.vietmate.account.dto.ProfileViewDto;
import com.vietmate.account.service.ProfileService;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Page;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DashboardControllerTest {

    private static final String EMAIL = "owner@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean ItineraryService itineraryService;
    @MockitoBean NotificationService notificationService;
    @MockitoBean CurrentUserService currentUserService;
    @MockitoBean ProfileService profileService;
    @MockitoBean PublicTripService publicTripService;

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(1L);
        when(notificationService.list(1L, 0)).thenReturn(Page.empty());
        ProfileViewDto profile = new ProfileViewDto();
        profile.setFullName("Trần Bình");
        when(profileService.getProfileView(EMAIL)).thenReturn(profile);
        when(publicTripService.favorites(1L)).thenReturn(List.of());
    }

    private static ItinerarySummary summary(long id, String title, LocalDate start, LocalDate end, TripStatus status) {
        return new ItinerarySummary(id, title, "Đà Lạt", start, end, null, status, false, true);
    }

    @Test
    void guestIsSentToSignIn() throws Exception {
        mockMvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());
    }

    @Test
    void showsOnlyUpcomingItinerariesAndRealLinks() throws Exception {
        LocalDate today = LocalDate.now();
        when(itineraryService.listMine(1L)).thenReturn(List.of(
                summary(10L, "Đà Lạt sắp tới", today.plusDays(5), today.plusDays(7), TripStatus.UPCOMING),
                summary(11L, "Huế đã xong", today.minusDays(10), today.minusDays(8), TripStatus.COMPLETED)));

        mockMvc.perform(get("/dashboard").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("upcomingCount", 1))
                .andExpect(model().attribute("completedCount", 1L))
                .andExpect(content().string(containsString("Xin chào, Trần Bình")))
                .andExpect(content().string(containsString("Đà Lạt sắp tới")))
                .andExpect(content().string(not(containsString("Huế đã xong"))))
                .andExpect(content().string(containsString("/itineraries/10")))
                .andExpect(content().string(containsString("/logout")))
                .andExpect(content().string(not(containsString("Minh Long"))));
    }

    @Test
    void createLinkOpensTheCreateForm() throws Exception {
        when(itineraryService.listMine(1L)).thenReturn(List.of());

        mockMvc.perform(get("/itineraries").param("create", "true").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("openCreate", true));
    }
}
