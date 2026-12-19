package com.vietmate.community;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.community.entity.Message;
import com.vietmate.community.entity.MessageStatus;
import com.vietmate.community.repository.MessageRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end Integration Tests for Real-time Group Chat (W9-5.9: UC068, UC069, GBR-07, GBR-08, GBR-09, DR-28, DR-29).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ChatIntegrationTest {

    // Valid 1x1 transparent PNG with real PNG signature & chunks
    private static final byte[] VALID_1X1_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private FileStorageService fileStorageService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<String> storedFilesToClean = new ArrayList<>();

    @AfterEach
    void cleanUpStoredTestFiles() {
        for (String relPath : storedFilesToClean) {
            fileStorageService.delete(relPath);
        }
        storedFilesToClean.clear();
    }

    @Test
    @DisplayName("IT-09 (UC068, UC069, GBR-09): Thành viên ACTIVE xem lịch sử chat SCR-26, gửi tin nhắn văn bản và đồng bộ JSON")
    void shouldLoadChatScreenSendTextMessageAndPreserveHistoryForActiveMember() throws Exception {
        Long tripId = 3L; // Seed Trip 3: Phượt Hà Giang mùa hoa (vietmate.contact+an@gmail.com is OWNER, vietmate.contact+hai@gmail.com is ACTIVE MEMBER)
        int beforeCount = messageRepository.findByTripIdAndStatusOrderByCreatedAtAsc(tripId, MessageStatus.VISIBLE).size();

        // 1. Load HTML page SCR-26
        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("vietmate.contact+hai@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("community/chat"))
                .andExpect(content().string(containsString("Phượt Hà Giang mùa hoa")));

        // 2. Send new text message via JSON REST endpoint
        String payload = "{\"content\":\"Điểm hẹn đoàn Hà Giang lúc 05:30 tại Mỹ Đình nhé!\"}";
        MvcResult postRes = mockMvc.perform(post("/trips/{tripId}/chat/messages", tripId)
                        .with(user("vietmate.contact+hai@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Điểm hẹn đoàn Hà Giang lúc 05:30 tại Mỹ Đình nhé!"))
                .andExpect(jsonPath("$.me").value(true))
                .andReturn();

        JsonNode createdNode = objectMapper.readTree(postRes.getResponse().getContentAsString());
        Long createdMsgId = createdNode.get("id").asLong();

        // 3. Verify DB persistence & chronological history endpoint (GBR-09)
        List<Message> afterList = messageRepository.findByTripIdAndStatusOrderByCreatedAtAsc(tripId, MessageStatus.VISIBLE);
        assertThat(afterList).hasSize(beforeCount + 1);
        assertThat(afterList.get(afterList.size() - 1).getId()).isEqualTo(createdMsgId);

        mockMvc.perform(get("/trips/{tripId}/chat/messages", tripId)
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Điểm hẹn đoàn Hà Giang lúc 05:30 tại Mỹ Đình nhé!")));
    }

    @Test
    @DisplayName("IT-10 (UC069, DR-29, GBR-07): Thành viên ACTIVE gửi tin nhắn đính kèm ảnh PNG thật và tải ảnh qua endpoint bảo mật")
    void shouldUploadChatPhotoAndStreamSecurelyToActiveMembersOnly() throws Exception {
        Long tripId = 3L;
        MockMultipartFile photo = new MockMultipartFile(
                "photos", "ma-pi-leng.png", "image/png", VALID_1X1_PNG
        );

        MvcResult uploadRes = mockMvc.perform(multipart("/trips/{tripId}/chat/messages", tripId)
                        .file(photo)
                        .param("content", "Ảnh toàn cảnh đèo Mã Pí Lèng")
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrls").isArray())
                .andExpect(jsonPath("$.displayImageUrls[0]").isNotEmpty())
                .andReturn();

        JsonNode json = objectMapper.readTree(uploadRes.getResponse().getContentAsString());
        String rawStoredPath = json.get("imageUrls").get(0).asText();
        String displayUrl = json.get("displayImageUrls").get(0).asText();
        storedFilesToClean.add(rawStoredPath);

        // Active member downloads the photo -> 200 OK image/png
        mockMvc.perform(get(displayUrl)
                        .with(user("vietmate.contact+hai@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));

        // LEFT member (vietmate.contact+dung@gmail.com left Trip 3 in seed.sql) is denied -> 403 Forbidden (GBR-07, DR-28)
        mockMvc.perform(get(displayUrl)
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("IT-11 (GBR-07, DR-28): Thành viên đã rời chuyến (LEFT) hoặc người ngoài nhóm bị chặn 403 trên cả xem và gửi chat")
    void shouldDenyChatAccessToLeftMemberAndOutsider() throws Exception {
        Long tripId = 3L; // vietmate.contact+dung@gmail.com has status = LEFT on Trip 3; vietmate.contact+em@gmail.com is outsider

        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/trips/{tripId}/chat/messages", tripId)
                        .with(user("vietmate.contact+em@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Xin vào chat\"}"))
                .andExpect(status().isForbidden());
    }
}

