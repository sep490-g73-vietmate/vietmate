package com.vietmate.history.controller;

import com.vietmate.history.dto.CompanionReviewDto;
import com.vietmate.history.dto.CreateReviewRequest;
import com.vietmate.history.dto.RecommendedTripDto;
import com.vietmate.history.dto.ShareRecommendedTripRequest;
import com.vietmate.history.dto.TripHistoryDto;
import com.vietmate.history.entity.RecommendedTripStatus;
import com.vietmate.history.service.HistoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HistoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HistoryService historyService;

    @Test
    @DisplayName("GET /history: Tra ve view lich su chuyen di thanh cong")
    void testGetHistory() throws Exception {
        TripHistoryDto tripDto = new TripHistoryDto(
                1L, "Trip Da Nang", "Da Nang",
                LocalDate.now().minusDays(5), LocalDate.now().minusDays(2),
                BigDecimal.valueOf(5000000), (byte) 4, 4L, true, false, 0L, "4N3D"
        );
        when(historyService.getTripHistory("traveler@vietmate.vn")).thenReturn(List.of(tripDto));
        when(historyService.getTripHistoryDetail(eq(1L), eq("traveler@vietmate.vn"))).thenReturn(tripDto);
        when(historyService.isTripRecommended(1L)).thenReturn(false);

        mockMvc.perform(get("/history")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("history/trip-history"))
                .andExpect(model().attributeExists("trips", "totalTrips", "selectedTrip"));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/reviews: Tra ve view danh gia ban dong hanh")
    void testGetCompanionReviews() throws Exception {
        TripHistoryDto tripDto = new TripHistoryDto(
                1L, "Trip Da Nang", "Da Nang",
                LocalDate.now().minusDays(5), LocalDate.now().minusDays(2),
                BigDecimal.valueOf(5000000), (byte) 4, 4L, true, false, 0L, "4N3D"
        );
        when(historyService.getTripHistoryDetail(eq(1L), eq("traveler@vietmate.vn"))).thenReturn(tripDto);
        when(historyService.getCompanionReviews(eq(1L), eq("traveler@vietmate.vn"))).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/trips/1/reviews")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("history/evaluate-companions"))
                .andExpect(model().attributeExists("trip", "reviews"));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/reviews: Gui danh gia thanh cong redirect")
    void testSubmitReviewForm() throws Exception {
        CompanionReviewDto reviewDto = new CompanionReviewDto(
                10L, 1L, 2L, "Traveler", null, 3L, "Reviewee", null, false, (byte) 5, null, "Great companion", LocalDateTime.now(), true
        );
        when(historyService.submitCompanionReview(eq(1L), eq("traveler@vietmate.vn"), any(CreateReviewRequest.class)))
                .thenReturn(reviewDto);

        mockMvc.perform(post("/trips/1/reviews")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .with(csrf())
                        .param("revieweeId", "3")
                        .param("rating", "5")
                        .param("comment", "Great companion"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/reviews"))
                .andExpect(flash().attributeExists("successMessage"));
    }

    @Test
    @DisplayName("GET /recommended-trips: Tra ve view danh sach de xuat")
    void testGetRecommendedTrips() throws Exception {
        RecommendedTripDto rec = new RecommendedTripDto(
                1L, 1L, 2L, "Owner", null, "Recommended Da Nang", "Summary",
                RecommendedTripStatus.VISIBLE, "Da Nang", LocalDate.now().minusDays(5),
                LocalDate.now().minusDays(2), BigDecimal.valueOf(5000000), (byte) 4,
                LocalDateTime.now(), "4N3D"
        );
        when(historyService.getRecommendedTrips()).thenReturn(List.of(rec));

        mockMvc.perform(get("/recommended-trips"))
                .andExpect(status().isOk())
                .andExpect(view().name("history/recommended-trips"))
                .andExpect(model().attributeExists("recommendedTrips", "totalCount"));
    }

    @Test
    @DisplayName("GET /recommended-trips: hai tab, lich trinh mau cua VietMate va chuyen nguoi dung da di")
    void sampleItinerariesAndSharedTripsAreInTwoTabs() throws Exception {
        RecommendedTripDto shared = new RecommendedTripDto(1L, 1L, 2L, "An", null, "Đà Nẵng 4 ngày", "S",
                RecommendedTripStatus.VISIBLE, "Đà Nẵng", LocalDate.now().minusDays(5), LocalDate.now().minusDays(2),
                BigDecimal.valueOf(5000000), (byte) 4, LocalDateTime.now(), "4N3D");
        RecommendedTripDto sample = new RecommendedTripDto(2L, 9L, 99L, "VietMate", null, "Đà Lạt 3 ngày", "S",
                RecommendedTripStatus.VISIBLE, "Đà Lạt", null, null, BigDecimal.valueOf(6000000), (byte) 2,
                LocalDateTime.now(), "");
        sample.setOfficial(true);
        sample.setDayCount(3);
        sample.setNightCount(2);
        when(historyService.getRecommendedTrips()).thenReturn(List.of(shared, sample));

        mockMvc.perform(get("/recommended-trips"))
                .andExpect(model().attribute("tab", "sample"))
                .andExpect(model().attribute("recommendedTrips", List.of(sample)));
        mockMvc.perform(get("/recommended-trips").param("tab", "shared"))
                .andExpect(model().attribute("recommendedTrips", List.of(shared)));
        mockMvc.perform(get("/recommended-trips").param("q", "da lat"))
                .andExpect(model().attribute("recommendedTrips", List.of(sample)));
        mockMvc.perform(get("/recommended-trips").param("q", "hue"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("recommendedTrips", List.of()));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/recommend: Chia se de xuat redirect")
    void testShareRecommendedTrip() throws Exception {
        RecommendedTripDto rec = new RecommendedTripDto(
                1L, 1L, 2L, "Owner", null, "Title", "Summary",
                RecommendedTripStatus.VISIBLE, "Da Nang", LocalDate.now().minusDays(5),
                LocalDate.now().minusDays(2), BigDecimal.valueOf(5000000), (byte) 4,
                LocalDateTime.now(), "4N3D"
        );
        when(historyService.shareRecommendedTrip(eq(1L), eq("owner@vietmate.vn"), any(ShareRecommendedTripRequest.class)))
                .thenReturn(rec);

        mockMvc.perform(post("/trips/1/recommend")
                        .with(user("owner@vietmate.vn").roles("TRAVELER"))
                        .with(csrf())
                        .param("title", "Da Nang Trip")
                        .param("summary", "Summary"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/history?tripId=1"))
                .andExpect(flash().attributeExists("successMessage"));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/unrecommend: Huy chia se de xuat redirect")
    void testUnshareRecommendedTrip() throws Exception {
        mockMvc.perform(post("/trips/1/unrecommend")
                        .with(user("owner@vietmate.vn").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/history?tripId=1"))
                .andExpect(flash().attributeExists("successMessage"));
    }
}
