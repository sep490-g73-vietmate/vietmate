package com.vietmate.account.controller;

import com.vietmate.account.dto.IdVerificationItem;
import com.vietmate.account.dto.IdVerificationStatus;
import com.vietmate.account.entity.VerificationStatus;
import com.vietmate.account.service.IdVerificationService;
import com.vietmate.account.service.VerificationRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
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

/** UC017 (Traveler side) and UC123 – UC125 (Admin side) of the ID verification. */
@SpringBootTest
@AutoConfigureMockMvc
class IdVerificationControllerTest {

    private static final String TRAVELER = "an.nguyen@gmail.com";
    private static final String ADMIN = "admin@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean IdVerificationService verificationService;
    @MockitoBean CurrentUserService currentUserService;

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId(TRAVELER)).thenReturn(5L);
        when(currentUserService.requireUserId(ADMIN)).thenReturn(1L);
    }

    @Test
    void travelerSeesTheFormWhenNotVerified() throws Exception {
        when(verificationService.status(5L)).thenReturn(new IdVerificationStatus(false, null, null, null));

        mockMvc.perform(get("/id-verifications").with(user(TRAVELER)))
                .andExpect(status().isOk())
                .andExpect(view().name("account/id-verification"))
                .andExpect(content().string(containsString("Gửi xác minh")))
                .andExpect(content().string(containsString("Trạng thái: Chưa gửi")))
                .andExpect(content().string(containsString("vm-account-nav")));   // account side menu (mockup)
    }

    @Test
    void submittingShowsMsg36() throws Exception {
        MockMultipartFile card = new MockMultipartFile("idCard", "cccd.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile back = new MockMultipartFile("idCardBack", "cccd-sau.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile face = new MockMultipartFile("portrait", "face.jpg", "image/jpeg", new byte[]{1});

        mockMvc.perform(multipart("/id-verifications").file(card).file(back).file(face).with(user(TRAVELER)).with(csrf()))
                .andExpect(redirectedUrl("/id-verifications"))
                .andExpect(flash().attribute("successMessage", IdVerificationController.MSG36));
        verify(verificationService).submit(eq(5L), any(), any(), any());
    }

    @Test
    void brokenRuleComesBackAsAMessage() throws Exception {
        doThrow(new VerificationRuleException("Vui lòng tải lên ảnh JPG hoặc PNG cho mặt trước, mặt sau CCCD và ảnh chân dung."))
                .when(verificationService).submit(eq(5L), any(), any(), any());

        mockMvc.perform(multipart("/id-verifications").with(user(TRAVELER)).with(csrf()))
                .andExpect(redirectedUrl("/id-verifications"))
                .andExpect(flash().attribute("errorMessage", containsString("JPG hoặc PNG")));
    }

    @Test
    void travelerCannotOpenTheAdminPages() throws Exception {
        mockMvc.perform(get("/admin/id-verifications").with(user(TRAVELER).roles("TRAVELER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/id-verifications/9/photos/id-card").with(user(TRAVELER).roles("TRAVELER")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(verificationService);
    }

    @Test
    void adminListsPendingRequests() throws Exception {
        when(verificationService.pending()).thenReturn(List.of(new IdVerificationItem(9L, 5L, "Nguyễn An", "an",
                TRAVELER, LocalDateTime.of(2026, 10, 28, 10, 0), VerificationStatus.PENDING, true, null)));

        mockMvc.perform(get("/admin/id-verifications").with(user(ADMIN).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nguyễn An")));
    }

    @Test
    void adminApprovesAndRejects() throws Exception {
        mockMvc.perform(post("/admin/id-verifications/9/approve").with(user(ADMIN).roles("ADMIN")).with(csrf()))
                .andExpect(redirectedUrl("/admin/id-verifications"));
        verify(verificationService).approve(9L, 1L);

        mockMvc.perform(post("/admin/id-verifications/9/reject").param("reason", "Ảnh mờ")
                        .with(user(ADMIN).roles("ADMIN")).with(csrf()))
                .andExpect(redirectedUrl("/admin/id-verifications"));
        verify(verificationService).reject(9L, 1L, "Ảnh mờ");
    }

    @Test
    void rejectWithoutReasonStaysOnTheRequest() throws Exception {
        doThrow(new VerificationRuleException("Hãy nhập lý do từ chối.")).when(verificationService).reject(9L, 1L, null);

        mockMvc.perform(post("/admin/id-verifications/9/reject").with(user(ADMIN).roles("ADMIN")).with(csrf()))
                .andExpect(redirectedUrl("/admin/id-verifications/9"))
                .andExpect(flash().attribute("errorMessage", "Hãy nhập lý do từ chối."));
    }
}
