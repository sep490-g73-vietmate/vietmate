package com.vietmate.itinerary.controller;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.entity.TransportFileKind;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.entity.VehicleType;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ItineraryControllerTest {

    private static final String EMAIL = "owner@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean ItineraryService itineraryService;
    @MockitoBean CurrentUserService currentUserService;

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(1L);
    }

    private static ItineraryView sampleView(boolean canEdit) {
        var transport = new ItineraryView.TransportInfo(VehicleType.COACH, LocalDateTime.of(2026, 11, 1, 6, 0),
                LocalDateTime.of(2026, 11, 1, 12, 0), "Ghế 12", false, false);
        var stop = new ItineraryView.Item(5L, 1, "Hồ Xuân Hương", "Đà Lạt", null, null, LocalTime.of(14, 0), LocalTime.of(15, 0),
                new BigDecimal("50000"), null, "Gần khách sạn", true, false, transport);
        var next = new ItineraryView.Item(6L, 2, "Chợ Đà Lạt", null, null, null, LocalTime.of(16, 0), LocalTime.of(17, 0),
                BigDecimal.ZERO, null, null, false, false, null);
        var day1 = new ItineraryView.Day(100L, 1, LocalDate.of(2026, 11, 1), null, new BigDecimal("50000"), List.of(stop, next));
        var day2 = new ItineraryView.Day(101L, 2, LocalDate.of(2026, 11, 2), null, BigDecimal.ZERO, List.of());
        return new ItineraryView(10L, "Đà Lạt cuối tuần", "Cuối tuần cùng gia đình", "Đà Lạt", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2),
                new BigDecimal("6000000"), 4, TripTravelStyle.BALANCED, null, TripStatus.DRAFT, false, canEdit,
                new BigDecimal("50000"), List.of(day1, day2));
    }

    @Test
    void oldTripAddressOpensTheItineraryPage() throws Exception {
        mockMvc.perform(get("/trips/10").with(user(EMAIL)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"));
    }

    @Test
    void guestIsSentToSignIn() throws Exception {
        mockMvc.perform(get("/itineraries")).andExpect(status().is3xxRedirection());
    }

    @Test
    void listShowsTheItineraries() throws Exception {
        when(itineraryService.listMine(1L)).thenReturn(List.of(new ItinerarySummary(10L, "Đà Lạt cuối tuần", "Đà Lạt",
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3), null, TripStatus.DRAFT, false, true)));

        mockMvc.perform(get("/itineraries").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/my-itineraries"))
                .andExpect(content().string(containsString("Đà Lạt cuối tuần")))
                .andExpect(content().string(containsString("3 ngày")));
    }

    @Test
    void detailPageHasDayTabsArrowsAndDragAndDrop() throws Exception {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));

        mockMvc.perform(get("/itineraries/10").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("it-tab")))
                .andExpect(content().string(containsString("it-leg")))
                .andExpect(content().string(containsString("/itineraries/10/days/100/reorder")))
                .andExpect(content().string(containsString("google.com/maps/dir")));
    }

    @Test
    void reorderSendsTheNewOrderToTheService() throws Exception {
        mockMvc.perform(post("/itineraries/10/days/100/reorder").with(user(EMAIL)).with(csrf())
                        .param("activityIds", "6", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10#day-100"));
        verify(itineraryService).reorderActivities(10L, 100L, 1L, List.of(6L, 5L));
    }

    @Test
    void createPageLocksTheAiChoice() throws Exception {
        mockMvc.perform(get("/itineraries/new").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/new-itinerary"))
                .andExpect(content().string(containsString("Sắp ra mắt")))
                .andExpect(content().string(containsString("Tạo lịch trình")));
    }

    @Test
    void createRedirectsToTheNewItinerary() throws Exception {
        when(itineraryService.create(eq(1L), any(ItineraryForm.class))).thenReturn(10L);

        mockMvc.perform(post("/itineraries").with(user(EMAIL)).with(csrf())
                        .param("title", "Đà Lạt").param("destination", "Đà Lạt")
                        .param("dayCount", "3").param("nightCount", "2").param("partySize", "4")
                        .param("budgetMinPerPerson", "1500000").param("budgetPerPerson", "2000000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"));
        verify(itineraryService).create(eq(1L), argThat(f -> f.getStartDate() == null && f.days() == 3
                && f.getBudget().longValue() == 8_000_000L));
    }

    @Test
    void createWithMissingFieldsShowsTheForm() throws Exception {
        mockMvc.perform(post("/itineraries").with(user(EMAIL)).with(csrf()).param("title", "").param("dayCount", "31"))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/new-itinerary"))
                .andExpect(model().attributeHasFieldErrors("form", "title", "destination", "dayCount", "nightCount"));
        verify(itineraryService, never()).create(any(), any());
    }

    @Test
    void ownerSeesTheEditTools() throws Exception {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));

        mockMvc.perform(get("/itineraries/10").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hồ Xuân Hương")))
                .andExpect(content().string(containsString("Xe khách")))
                .andExpect(content().string(containsString("class=\"vm-add\">Thêm địa điểm</summary>")))
                .andExpect(content().string(containsString("Mở khóa")));
    }

    @Test
    void memberSeesNoEditTools() throws Exception {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(false));

        mockMvc.perform(get("/itineraries/10").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chỉ chủ chuyến được sửa lịch trình")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("class=\"vm-add\">Thêm địa điểm</summary>"))));
    }

    @Test
    void strangerIsForbidden() throws Exception {
        when(itineraryService.view(10L, 1L)).thenThrow(new AccessDeniedException("no"));

        mockMvc.perform(get("/itineraries/10").with(user(EMAIL))).andExpect(status().isForbidden());
    }

    @Test
    void brokenRuleComesBackAsAMessage() throws Exception {
        doThrow(new ItineraryRuleException("Hoạt động đã khóa không đổi thứ tự được. Hãy mở khóa trước."))
                .when(itineraryService).moveActivity(10L, 5L, 1L, ItineraryService.Direction.UP);

        mockMvc.perform(post("/itineraries/10/activities/5/move").param("direction", "UP").with(user(EMAIL)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"))
                .andExpect(flash().attribute("errorMessage", containsString("đã khóa")));
    }

    @Test
    void addActivityCallsTheService() throws Exception {
        mockMvc.perform(post("/itineraries/10/days/100/activities").with(user(EMAIL)).with(csrf())
                        .param("placeName", "Chợ Đà Lạt").param("startTime", "19:00").param("endTime", "21:00"))
                .andExpect(status().is3xxRedirection());
        verify(itineraryService).addActivity(eq(10L), eq(100L), eq(1L), any(ActivityForm.class));
    }

    @Test
    void refusedActivityKeepsTheTypedValuesAndTheMessageOfItsDay() throws Exception {   // DEF-32
        doThrow(new ItineraryRuleException("Giờ kết thúc phải sau giờ bắt đầu."))
                .when(itineraryService).addActivity(eq(10L), eq(100L), eq(1L), any(ActivityForm.class));

        mockMvc.perform(post("/itineraries/10/days/100/activities").with(user(EMAIL)).with(csrf())
                        .param("placeName", "Chợ Đà Lạt").param("startTime", "21:00").param("endTime", "19:00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("failedDayId", 100L))
                .andExpect(flash().attribute("activityError", containsString("Giờ kết thúc")))
                .andExpect(flash().attribute("failedActivity",
                        org.hamcrest.Matchers.hasProperty("placeName", org.hamcrest.Matchers.is("Chợ Đà Lạt"))));
    }

    @Test
    void editInfoPageRenders() throws Exception {
        ItineraryForm f = new ItineraryForm();
        f.setTitle("Đà Lạt");
        f.setDestination("Đà Lạt");
        f.setStartDate(LocalDate.of(2026, 11, 1));
        f.setEndDate(LocalDate.of(2026, 11, 2));
        when(itineraryService.editForm(10L, 1L)).thenReturn(f);

        mockMvc.perform(get("/itineraries/10/edit").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/itinerary-info"));
    }

    @Test
    void editActivityPageRenders() throws Exception {
        ActivityForm f = new ActivityForm();
        f.setPlaceName("Hồ Xuân Hương");
        when(itineraryService.activityForm(10L, 5L, 1L)).thenReturn(f);

        mockMvc.perform(get("/itineraries/10/activities/5/edit").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/activity-edit"))
                .andExpect(model().attribute("activityForm", f));
    }

    @Test
    void savingTransportUploadsTheChosenFiles() throws Exception {
        MockMultipartFile photo = new MockMultipartFile("vehiclePhoto", "xe.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile empty = new MockMultipartFile("receipt", "", "application/octet-stream", new byte[0]);

        mockMvc.perform(multipart("/itineraries/10/activities/5/transport").file(photo).file(empty)
                        .param("vehicleType", "COACH").with(user(EMAIL)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"));

        verify(itineraryService).saveTransport(eq(10L), eq(5L), eq(1L), any(TransportForm.class));
        verify(itineraryService).attachTransportFile(eq(10L), eq(5L), eq(1L), eq(TransportFileKind.VEHICLE_PHOTO), any());
        verify(itineraryService, never()).attachTransportFile(eq(10L), eq(5L), eq(1L), eq(TransportFileKind.RECEIPT), any());
    }

    @Test
    void badTransportFileComesBackAsAMessage() throws Exception {
        MockMultipartFile exe = new MockMultipartFile("receipt", "x.exe", "application/octet-stream", new byte[]{1});
        doThrow(new ItineraryRuleException("Chỉ nhận tệp JPG, PNG hoặc PDF."))
                .when(itineraryService).attachTransportFile(eq(10L), eq(5L), eq(1L), eq(TransportFileKind.RECEIPT), any());

        mockMvc.perform(multipart("/itineraries/10/activities/5/transport").file(exe)
                        .param("vehicleType", "TRAIN").with(user(EMAIL)).with(csrf()))
                .andExpect(redirectedUrl("/itineraries/10"))
                .andExpect(flash().attribute("errorMessage", containsString("JPG, PNG hoặc PDF")));
    }

    @Test
    void memberOpensTheReceiptInline() throws Exception {
        when(itineraryService.transportFile(10L, 5L, 1L, TransportFileKind.RECEIPT))
                .thenReturn(new TransportFile(new ByteArrayResource("pdf".getBytes()), "application/pdf", "receipt.pdf"));

        mockMvc.perform(get("/itineraries/10/activities/5/transport/files/receipt").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(content().bytes("pdf".getBytes()));
    }

    @Test
    void removingAPhotoCallsTheService() throws Exception {
        mockMvc.perform(post("/itineraries/10/activities/5/transport/files/vehicle-photo/delete").with(user(EMAIL)).with(csrf()))
                .andExpect(redirectedUrl("/itineraries/10"))
                .andExpect(flash().attribute("successMessage", "Đã xóa ảnh xe."));
        verify(itineraryService).removeTransportFile(10L, 5L, 1L, TransportFileKind.VEHICLE_PHOTO);
    }

    @Test
    void editPagesOfACompletedTripGoBackWithAMessage() throws Exception {
        ItineraryRuleException done = new ItineraryRuleException("Chuyến đi đã kết thúc, không thể thay đổi lịch trình.");
        when(itineraryService.editForm(10L, 1L)).thenThrow(done);
        when(itineraryService.activityForm(10L, 5L, 1L)).thenThrow(done);

        for (String url : List.of("/itineraries/10/edit", "/itineraries/10/activities/5/edit")) {
            mockMvc.perform(get(url).with(user(EMAIL)))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/itineraries/10"))
                    .andExpect(flash().attribute("errorMessage", containsString("đã kết thúc")));
        }
    }

    // ---- W13-2.3: time change with preview, highlight and undo ----

    private static com.vietmate.itinerary.dto.TimeChange.Snapshot snap(long id, String start, String end) {
        return new com.vietmate.itinerary.dto.TimeChange.Snapshot(id, 100L, (short) id, LocalTime.parse(start), LocalTime.parse(end),
                "Stop " + id, false);
    }

    @Test
    void quickTimeHighlightsTheMovedStopsAndOffersUndo() throws Exception {
        var before = List.of(snap(5, "14:00", "15:00"), snap(6, "16:00", "17:00"));
        var after = List.of(snap(5, "14:30", "15:30"), snap(6, "16:30", "17:30"));
        when(itineraryService.timeSnapshot(10L, 1L)).thenReturn(before, after);
        var session = new org.springframework.mock.web.MockHttpSession();

        mockMvc.perform(post("/itineraries/10/activities/5/quick-time").with(user(EMAIL)).with(csrf()).session(session)
                        .param("dayId", "100").param("startTime", "14:30").param("endTime", "15:30").param("cascadeBelow", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("timeUndo", true))
                .andExpect(flash().attribute("successMessage", containsString("dời giờ 1 địa điểm")));

        mockMvc.perform(post("/itineraries/10/time-undo").with(user(EMAIL)).with(csrf()).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", containsString("hoàn tác")));
        verify(itineraryService).restoreTimes(10L, 1L, before);
    }

    @Test
    void undoWithoutAStoredChangeShowsAMessage() throws Exception {
        mockMvc.perform(post("/itineraries/10/time-undo").with(user(EMAIL)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("Không còn thay đổi")));
        verify(itineraryService, never()).restoreTimes(any(), any(), any());
    }

    @Test
    void previewAnswersWithTheOldAndNewTimes() throws Exception {
        var shift = new com.vietmate.itinerary.dto.TimeChange.Shift(6L, "Chợ Đà Lạt", LocalTime.of(16, 0), LocalTime.of(17, 0),
                LocalTime.of(16, 30), LocalTime.of(17, 30), false);
        when(itineraryService.previewActivityTime(10L, 5L, 1L, LocalTime.of(14, 30), LocalTime.of(15, 30), true))
                .thenReturn(new com.vietmate.itinerary.dto.TimeChange.Preview(true, null, List.of(shift), List.of("Khách sạn"), List.of()));

        mockMvc.perform(get("/itineraries/10/activities/5/quick-time/preview").with(user(EMAIL))
                        .param("startTime", "14:30").param("endTime", "15:30"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("16:00 – 17:00")))
                .andExpect(content().string(containsString("16:30 – 17:30")))
                .andExpect(content().string(containsString("+30 phút")))
                .andExpect(content().string(containsString("Khách sạn")));
    }

    @Test
    void movedStopShowsTheOldTimeStruckAndTheChip() throws Exception {
        when(itineraryService.view(10L, 1L)).thenReturn(sampleView(true));
        var shift = new com.vietmate.itinerary.dto.TimeChange.Shift(6L, "Chợ Đà Lạt", LocalTime.of(15, 30), LocalTime.of(16, 30),
                LocalTime.of(16, 0), LocalTime.of(17, 0), false);

        mockMvc.perform(get("/itineraries/10").with(user(EMAIL))
                        .flashAttr("timeShifts", java.util.Map.of(6L, shift)).flashAttr("timeUndo", true)
                        .flashAttr("successMessage", "Đã lưu giờ mới và dời giờ 1 địa điểm phía dưới."))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("it-act--shifted")))
                .andExpect(content().string(containsString("15:30 – 16:30")))
                .andExpect(content().string(containsString("+30 phút")))
                .andExpect(content().string(containsString("Hoàn tác")));
    }
}
