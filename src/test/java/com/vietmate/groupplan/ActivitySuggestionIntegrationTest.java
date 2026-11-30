package com.vietmate.groupplan;

import com.vietmate.groupplan.entity.ActivitySuggestion;
import com.vietmate.groupplan.entity.SuggestionStatus;
import com.vietmate.groupplan.repository.ActivitySuggestionRepository;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end Integration Tests for Activity Suggestions (UC070, UC112, UC113; DR-30, DR-31, GBR-02).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ActivitySuggestionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ActivitySuggestionRepository suggestionRepository;

    @Autowired
    private ItineraryService itineraryService;

    @Autowired
    private CurrentUserService currentUserService;

    @Test
    @DisplayName("IT-12 (UC070 -> GBR-02 -> UC112): Thành viên đề xuất hoạt động -> Chặn non-owner duyệt -> Chủ chuyến duyệt thêm vào lịch trình thật")
    void shouldSuggestApproveAndCreateRealItineraryActivityEndToEnd() throws Exception {
        Long tripId = 3L; // Seed Trip 3: UPCOMING, owner = vietmate.contact+an@gmail.com, active member = vietmate.contact+hai@gmail.com
        Long ownerUserId = currentUserService.requireUserId("vietmate.contact+an@gmail.com");
        ItineraryView beforeItinerary = itineraryService.view(tripId, ownerUserId);
        Long targetDayId = beforeItinerary.days().get(0).id();
        int beforeDay1Count = beforeItinerary.days().get(0).activities().size();

        // 1. Active member submits a new suggestion (UC070)
        mockMvc.perform(post("/trips/{tripId}/group/suggestions", tripId)
                        .with(user("vietmate.contact+hai@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("activityName", "Check-in Cột cờ Lũng Cú sáng sớm")
                        .param("description", "Leo 839 bậc thang ngắm toàn cảnh cực Bắc"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/3/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        List<ActivitySuggestion> list = suggestionRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId);
        ActivitySuggestion created = list.stream()
                .filter(s -> "Check-in Cột cờ Lũng Cú sáng sớm".equals(s.getActivityName()))
                .findFirst()
                .orElseThrow();
        assertThat(created.getStatus()).isEqualTo(SuggestionStatus.PENDING);

        // 2. Regular member attempting to approve receives 403 Forbidden (GBR-02, DR-31)
        mockMvc.perform(post("/trips/{tripId}/group/suggestions/{sid}/approve", tripId, created.getId())
                        .with(user("vietmate.contact+hai@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("dayId", targetDayId.toString()))
                .andExpect(status().isForbidden());

        // 3. Trip Owner approves and places into Day 1 (UC112, DR-31)
        mockMvc.perform(post("/trips/{tripId}/group/suggestions/{sid}/approve", tripId, created.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("dayId", targetDayId.toString())
                        .param("estimatedCost", "50000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/3/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        ActivitySuggestion afterApprove = suggestionRepository.findById(created.getId()).orElseThrow();
        assertThat(afterApprove.getStatus()).isEqualTo(SuggestionStatus.ACCEPTED);
        assertThat(afterApprove.getAcceptedActivityId()).isNotNull();
        assertThat(afterApprove.getRespondedAt()).isNotNull();

        ItineraryView afterItinerary = itineraryService.view(tripId, ownerUserId);
        assertThat(afterItinerary.days().get(0).activities()).hasSize(beforeDay1Count + 1);
        assertThat(afterItinerary.days().get(0).activities())
                .anyMatch(item -> "Check-in Cột cờ Lũng Cú sáng sớm".equals(item.placeName()));
    }

    @Test
    @DisplayName("IT-13 (UC070 -> UC113 -> DR-31): Chủ chuyến từ chối đề xuất và ngăn chặn duyệt lại đề xuất đã quyết định")
    void shouldRejectSuggestionAndPreventSecondDecisionEndToEnd() throws Exception {
        Long tripId = 3L;

        // 1. Active member creates suggestion
        mockMvc.perform(post("/trips/{tripId}/group/suggestions", tripId)
                        .with(user("vietmate.contact+chi@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("activityName", "Cắm trại qua đêm trên đỉnh đèo")
                        .param("description", "Nhiệt độ ban đêm xuống dưới 10 độ"))
                .andExpect(status().is3xxRedirection());

        ActivitySuggestion created = suggestionRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId).stream()
                .filter(s -> "Cắm trại qua đêm trên đỉnh đèo".equals(s.getActivityName()))
                .findFirst()
                .orElseThrow();

        // 2. Trip Owner rejects suggestion (UC113)
        mockMvc.perform(post("/trips/{tripId}/group/suggestions/{sid}/reject", tripId, created.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/3/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        ActivitySuggestion rejected = suggestionRepository.findById(created.getId()).orElseThrow();
        assertThat(rejected.getStatus()).isEqualTo(SuggestionStatus.REJECTED);
        assertThat(rejected.getAcceptedActivityId()).isNull();
        assertThat(rejected.getRespondedAt()).isNotNull();

        // 3. Attempting to approve an already REJECTED suggestion flashes errorMessage and keeps REJECTED (DR-31)
        mockMvc.perform(post("/trips/{tripId}/group/suggestions/{sid}/approve", tripId, created.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(suggestionRepository.findById(created.getId()).orElseThrow().getStatus())
                .isEqualTo(SuggestionStatus.REJECTED);

        // 4. Outsider/LEFT member cannot view SCR-27 (DR-30, GBR-07)
        mockMvc.perform(get("/trips/{tripId}/group/suggestions", tripId)
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/trips/{tripId}/group/suggestions", 4L)
                        .with(user("vietmate.contact+chi@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chưa có đề xuất hoạt động nào")));
    }
}

