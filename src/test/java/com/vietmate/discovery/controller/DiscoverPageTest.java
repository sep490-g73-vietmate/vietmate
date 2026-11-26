package com.vietmate.discovery.controller;

import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SCR-20: the trip cards render completely, also when the match score has no value (W10-3.19 card). */
@SpringBootTest
@AutoConfigureMockMvc
class DiscoverPageTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean PublicTripService tripService;

    private static DiscoveryViews.TripCard card(String title, MatchResult match) {
        return new DiscoveryViews.TripCard(3L, title, "Hà Giang", LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 6), 4,
                new BigDecimal("12000000"), new BigDecimal("2000000"), new BigDecimal("2400000"), 5, TripTravelStyle.ADVENTUROUS, 3, 2, 1L, "Nguyễn Văn An", true,
                match, false, true);
    }

    @Test
    void cardWithoutAMatchPercentIsRenderedToTheEnd() throws Exception {
        when(tripService.search(any(), anyInt(), any())).thenReturn(new PageImpl<>(List.of(
                card("Chuyến không có điểm", new MatchResult(null, List.of())),
                card("Chuyến có điểm", new MatchResult(86, List.of())))));

        mockMvc.perform(get("/discover"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chuyến không có điểm")))
                .andExpect(content().string(containsString("★ 86% phù hợp")))
                .andExpect(content().string(not(containsString("null% phù hợp"))))
                .andExpect(content().string(containsString("2.400.000")))
                .andExpect(content().string(containsString("Còn 2 chỗ")))
                .andExpect(content().string(containsString("© 2026 VietMate")));
    }
}
