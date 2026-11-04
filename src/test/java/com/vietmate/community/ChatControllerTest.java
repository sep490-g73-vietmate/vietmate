package com.vietmate.community;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.ChatRoomViewDto;
import com.vietmate.community.dto.SendMessageRequest;
import com.vietmate.community.service.ChatService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private ChatService chatService;

    @Test
    @DisplayName("GET /trips/{tripId}/chat (HTML): returns 200 OK and renders dynamic messages & trip header")
    void shouldReturnChatViewForActiveMember() throws Exception {
        Long tripId = 10L;
        ChatMessageDto dto = new ChatMessageDto(
                1L, tripId, 5L, "An Nguyen", "/avatar.png", "Hello everyone!", List.of(), LocalDateTime.now(), true);
        ChatRoomViewDto room = new ChatRoomViewDto();
        room.setTripId(tripId);
        room.setTripTitle("Phượt Hà Giang mùa hoa");
        room.setDestination("Hà Giang");
        room.setStatusLabel("Sắp khởi hành");
        room.setCurrentUserName("An Nguyen");
        room.setCurrentUserEmail("an.nguyen@gmail.com");

        when(chatService.getMessageHistory(eq(tripId), eq("an.nguyen@gmail.com"))).thenReturn(List.of(dto));
        when(chatService.getChatRoomView(eq(tripId), eq("an.nguyen@gmail.com"))).thenReturn(room);

        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("community/chat"))
                .andExpect(model().attributeExists("messages", "chatRoom", "tripId"))
                .andExpect(content().string(containsString("Phượt Hà Giang mùa hoa")))
                .andExpect(content().string(containsString("Hello everyone!")))
                .andExpect(content().string(containsString("Bạn (An Nguyen)")))
                .andExpect(content().string(not(containsString("Bạn bè"))));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat (HTML): renders empty state card when trip has no messages")
    void shouldRenderEmptyStateWhenTripHasNoMessages() throws Exception {
        Long tripId = 4L;
        when(chatService.getMessageHistory(eq(tripId), eq("chi.le@gmail.com"))).thenReturn(List.of());

        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("chi.le@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("community/chat"))
                .andExpect(content().string(containsString("Chưa có tin nhắn nào trong chuyến đi này")));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat (JSON): returns 200 OK and message list as JSON")
    void shouldReturnChatMessagesJsonForActiveMember() throws Exception {
        Long tripId = 10L;
        ChatMessageDto dto = new ChatMessageDto(
                1L, tripId, 5L, "An Nguyen", "/avatar.png", "Hello everyone!", List.of(), LocalDateTime.now(), true);
        when(chatService.getMessageHistory(eq(tripId), eq("an.nguyen@gmail.com"))).thenReturn(List.of(dto));

        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].content").value("Hello everyone!"));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat/messages: returns 200 OK and JSON array")
    void shouldReturnMessagesFromApiEndpoint() throws Exception {
        Long tripId = 10L;
        ChatMessageDto dto = new ChatMessageDto(
                1L, tripId, 5L, "An Nguyen", "/avatar.png", "Hello everyone!", List.of(), LocalDateTime.now(), true);
        when(chatService.getMessageHistory(eq(tripId), eq("an.nguyen@gmail.com"))).thenReturn(List.of(dto));

        mockMvc.perform(get("/trips/{tripId}/chat/messages", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].senderName").value("An Nguyen"));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/chat/messages (JSON): returns 201 Created on valid message")
    void shouldSendMessageJsonSuccessfully() throws Exception {
        Long tripId = 10L;
        SendMessageRequest req = new SendMessageRequest("Meeting point at 7 AM");
        ChatMessageDto created = new ChatMessageDto(
                2L, tripId, 5L, "An Nguyen", "/avatar.png", req.getContent(), List.of(), LocalDateTime.now(), true);

        when(chatService.sendMessage(eq(tripId), eq("an.nguyen@gmail.com"), any(SendMessageRequest.class), isNull()))
                .thenReturn(created);

        mockMvc.perform(post("/trips/{tripId}/chat/messages", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2L))
                .andExpect(jsonPath("$.content").value("Meeting point at 7 AM"));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/chat/messages (JSON): returns 400 Bad Request when content > 1000 chars")
    void shouldRejectSendMessageWhenContentExceedsMax() throws Exception {
        Long tripId = 10L;
        String tooLong = "x".repeat(1001);
        SendMessageRequest req = new SendMessageRequest(tooLong);

        mockMvc.perform(post("/trips/{tripId}/chat/messages", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /trips/{tripId}/chat/messages (Multipart): returns 201 Created with photo upload")
    void shouldSendMessageMultipartSuccessfully() throws Exception {
        Long tripId = 10L;
        MockMultipartFile file = new MockMultipartFile("photos", "scenery.jpg", "image/jpeg", "image-content".getBytes());

        ChatMessageDto created = new ChatMessageDto(
                3L, tripId, 5L, "An Nguyen", "/avatar.png", "Scenic shot", List.of("trips/10/chat/scenery.jpg"), LocalDateTime.now(), true);

        when(chatService.sendMessage(eq(tripId), eq("an.nguyen@gmail.com"), any(SendMessageRequest.class), anyList()))
                .thenReturn(created);

        mockMvc.perform(multipart("/trips/{tripId}/chat/messages", tripId)
                        .file(file)
                        .param("content", "Scenic shot")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3L))
                .andExpect(jsonPath("$.imageUrls[0]").value("trips/10/chat/scenery.jpg"))
                .andExpect(jsonPath("$.displayImageUrls[0]").value("/trips/10/chat/files/scenery.jpg"));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/chat/messages (Multipart): returns 400 Bad Request on FileStorageException (DR-29)")
    void shouldReturn400WhenPhotoUploadFailsStorageValidation() throws Exception {
        Long tripId = 10L;
        MockMultipartFile oversized = new MockMultipartFile("photos", "huge.jpg", "image/jpeg", "too-big".getBytes());

        when(chatService.sendMessage(eq(tripId), eq("an.nguyen@gmail.com"), any(SendMessageRequest.class), anyList()))
                .thenThrow(new FileStorageException("Kích thước tệp vượt quá 5MB."));

        mockMvc.perform(multipart("/trips/{tripId}/chat/messages", tripId)
                        .file(oversized)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Kích thước tệp vượt quá 5MB."));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/chat/send: submits HTML form with CSRF and redirects to chat page")
    void shouldSendMessageViaFormPostAndRedirectToChat() throws Exception {
        Long tripId = 10L;

        mockMvc.perform(multipart("/trips/{tripId}/chat/send", tripId)
                        .param("content", "Tin nhắn từ form")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/10/chat"));

        verify(chatService).sendMessage(eq(tripId), eq("an.nguyen@gmail.com"), any(SendMessageRequest.class), any());
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat/files/{filename}: streams image for active member (GBR-07)")
    void shouldStreamChatAttachmentForActiveMember() throws Exception {
        Long tripId = 10L;
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
        when(chatService.loadChatAttachment(eq(tripId), eq("scenery.png"), eq("an.nguyen@gmail.com")))
                .thenReturn(new ByteArrayResource(pngBytes));

        mockMvc.perform(get("/trips/{tripId}/chat/files/{filename}", tripId, "scenery.png")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(pngBytes));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat/files/{filename}: returns 403 Forbidden for outsider/removed member (GBR-07, DR-28)")
    void shouldReturn403WhenOutsiderRequestsChatAttachment() throws Exception {
        Long tripId = 10L;
        when(chatService.loadChatAttachment(eq(tripId), eq("scenery.jpg"), eq("outsider@vietmate.vn")))
                .thenThrow(new AccessDeniedException("Not an active member"));

        mockMvc.perform(get("/trips/{tripId}/chat/files/{filename}", tripId, "scenery.jpg")
                        .with(user("outsider@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /trips/{tripId}/chat: returns 403 Forbidden when user is not active member (GBR-07, DR-28)")
    void shouldReturn403WhenUserIsNotActiveMember() throws Exception {
        Long tripId = 10L;
        when(chatService.getMessageHistory(eq(tripId), eq("outsider@vietmate.vn")))
                .thenThrow(new AccessDeniedException("Not a member of trip 10"));

        mockMvc.perform(get("/trips/{tripId}/chat", tripId)
                        .with(user("outsider@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /trips/{tripId}/group/chat: redirects to /trips/{tripId}/chat")
    void shouldRedirectGroupChatToMainChat() throws Exception {
        Long tripId = 10L;

        mockMvc.perform(get("/trips/{tripId}/group/chat", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/10/chat"));
    }
}
