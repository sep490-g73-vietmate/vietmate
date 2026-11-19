package com.vietmate.community;

import com.vietmate.community.controller.ChatController;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.SendMessageRequest;
import com.vietmate.community.service.ChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatWebSocketBroadcastTest {

    @Mock
    private ChatService chatService;

    @Mock
    private MessageSource messageSource;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private ChatController chatController;

    private Principal principal;

    @BeforeEach
    void setUp() {
        chatController = new ChatController(chatService, messageSource, messagingTemplate);
        principal = () -> "an.nguyen@gmail.com";
    }

    @Test
    @DisplayName("WebSocket STOMP: sendMessageWebSocket saves message and broadcasts to /topic/trips/{tripId}/chat")
    void shouldHandleWebSocketChatAndBroadcast() {
        Long tripId = 1L;
        SendMessageRequest request = new SendMessageRequest();
        request.setContent("Xin chào nhóm qua WebSocket!");

        ChatMessageDto dto = new ChatMessageDto(
                10L, tripId, 5L, "An Nguyen", "/avatar.png",
                request.getContent(), List.of(), LocalDateTime.now(), true);
        dto.setSenderEmail("an.nguyen@gmail.com");

        when(chatService.sendMessage(tripId, "an.nguyen@gmail.com", request, null)).thenReturn(dto);

        chatController.sendMessageWebSocket(tripId, request, principal);

        verify(chatService).sendMessage(tripId, "an.nguyen@gmail.com", request, null);
        verify(messagingTemplate).convertAndSend(eq("/topic/trips/1/chat"), eq(dto));
    }

    @Test
    @DisplayName("HTTP JSON: sendMessageJson saves message and broadcasts to /topic/trips/{tripId}/chat")
    void shouldBroadcastOnSendMessageJson() {
        Long tripId = 1L;
        SendMessageRequest request = new SendMessageRequest();
        request.setContent("Tin nhắn REST JSON");

        ChatMessageDto dto = new ChatMessageDto(
                11L, tripId, 5L, "An Nguyen", "/avatar.png",
                request.getContent(), List.of(), LocalDateTime.now(), true);
        dto.setSenderEmail("an.nguyen@gmail.com");

        when(chatService.sendMessage(tripId, "an.nguyen@gmail.com", request, null)).thenReturn(dto);

        ResponseEntity<ChatMessageDto> response = chatController.sendMessageJson(tripId, request, principal);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isEqualTo(dto);
        verify(messagingTemplate).convertAndSend(eq("/topic/trips/1/chat"), eq(dto));
    }

    @Test
    @DisplayName("HTTP Multipart: sendMessageMultipart saves message with photos and broadcasts to /topic/trips/{tripId}/chat")
    void shouldBroadcastOnSendMessageMultipart() {
        Long tripId = 1L;
        SendMessageRequest request = new SendMessageRequest();
        request.setContent("Ảnh chuyến đi");
        MockMultipartFile file = new MockMultipartFile("photos", "test.png", "image/png", new byte[]{1, 2, 3});

        ChatMessageDto dto = new ChatMessageDto(
                12L, tripId, 5L, "An Nguyen", "/avatar.png",
                request.getContent(), List.of("/trips/1/chat/files/test.png"), LocalDateTime.now(), true);
        dto.setSenderEmail("an.nguyen@gmail.com");

        when(chatService.sendMessage(tripId, "an.nguyen@gmail.com", request, List.of(file))).thenReturn(dto);

        ResponseEntity<ChatMessageDto> response = chatController.sendMessageMultipart(
                tripId, request, List.of(file), null, principal);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verify(messagingTemplate).convertAndSend(eq("/topic/trips/1/chat"), eq(dto));
    }
}
