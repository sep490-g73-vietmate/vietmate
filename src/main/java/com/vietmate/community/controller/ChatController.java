package com.vietmate.community.controller;

import com.vietmate.common.exception.BusinessException;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.ChatRoomViewDto;
import com.vietmate.community.dto.SendMessageRequest;
import com.vietmate.community.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Controller for real-time group chat (SCR-26, UC068, UC069).
 * Owner: Long.
 */
@Controller
public class ChatController {

    private final ChatService chatService;
    private final MessageSource messageSource;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatController(ChatService chatService) {
        this(chatService, null, null);
    }

    public ChatController(ChatService chatService, MessageSource messageSource) {
        this(chatService, messageSource, null);
    }

    @Autowired
    public ChatController(ChatService chatService,
                          @Autowired(required = false) MessageSource messageSource,
                          @Autowired(required = false) SimpMessagingTemplate messagingTemplate) {
        this.chatService = chatService;
        this.messageSource = messageSource;
        this.messagingTemplate = messagingTemplate;
    }

    /**
     * Loads historical messages as JSON for active trip members (UC068, GBR-07, DR-28).
     */
    @GetMapping(value = "/trips/{tripId}/chat", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<List<ChatMessageDto>> getChatMessagesJson(
            @PathVariable Long tripId,
            Principal principal) {
        List<ChatMessageDto> messages = chatService.getMessageHistory(tripId, principal.getName());
        return ResponseEntity.ok(messages);
    }

    /**
     * Displays the SCR-26 group chat page populated with real DB messages & trip metadata (UC068).
     */
    @GetMapping(value = "/trips/{tripId}/chat")
    public String getChatPage(
            @PathVariable Long tripId,
            Model model,
            Principal principal) {
        List<ChatMessageDto> messages = chatService.getMessageHistory(tripId, principal.getName());
        ChatRoomViewDto chatRoom = chatService.getChatRoomView(tripId, principal.getName());
        if (chatRoom == null) {
            chatRoom = new ChatRoomViewDto();
            chatRoom.setTripId(tripId);
            chatRoom.setCurrentUserEmail(principal.getName());
            chatRoom.setCurrentUserName(principal.getName());
            chatRoom.setCurrentUserInitials(ChatMessageDto.computeInitials(principal.getName()));
        }
        model.addAttribute("messages", messages != null ? messages : List.of());
        model.addAttribute("chatRoom", chatRoom);
        model.addAttribute("tripId", tripId);
        return "community/chat";
    }

    /**
     * REST endpoint to load message history for real-time polling / AJAX (UC068).
     */
    @GetMapping(value = "/trips/{tripId}/chat/messages", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<List<ChatMessageDto>> getMessages(
            @PathVariable Long tripId,
            Principal principal) {
        List<ChatMessageDto> messages = chatService.getMessageHistory(tripId, principal.getName());
        return ResponseEntity.ok(messages);
    }

    /**
     * WebSocket STOMP endpoint for sending real-time chat messages (UC069, GBR-07, GBR-08).
     */
    @MessageMapping("/trips/{tripId}/chat")
    public void sendMessageWebSocket(
            @DestinationVariable Long tripId,
            @Valid @Payload SendMessageRequest request,
            Principal principal) {
        ChatMessageDto created = chatService.sendMessage(tripId, principal.getName(), request, null);
        broadcastChatMessage(tripId, created);
    }

    /**
     * Sends a text-only chat message via JSON request body (UC069).
     */
    @PostMapping(value = "/trips/{tripId}/chat/messages", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<ChatMessageDto> sendMessageJson(
            @PathVariable Long tripId,
            @Valid @RequestBody SendMessageRequest request,
            Principal principal) {
        ChatMessageDto created = chatService.sendMessage(tripId, principal.getName(), request, null);
        broadcastChatMessage(tripId, created);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Sends a chat message with optional photos via multipart form data (UC069, GBR-08, DR-29).
     */
    @PostMapping(value = "/trips/{tripId}/chat/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<ChatMessageDto> sendMessageMultipart(
            @PathVariable Long tripId,
            @Valid @ModelAttribute SendMessageRequest request,
            @RequestParam(value = "photos", required = false) List<MultipartFile> photos,
            @RequestParam(value = "images", required = false) List<MultipartFile> images,
            Principal principal) {
        List<MultipartFile> files = (photos != null && !photos.isEmpty()) ? photos : images;
        ChatMessageDto created = chatService.sendMessage(tripId, principal.getName(), request, files);
        broadcastChatMessage(tripId, created);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Server-side form fallback for sending a chat message (progressive enhancement with CSRF).
     */
    @PostMapping(value = "/trips/{tripId}/chat/send")
    public String sendMessageForm(
            @PathVariable Long tripId,
            @ModelAttribute SendMessageRequest request,
            @RequestParam(value = "photos", required = false) List<MultipartFile> photos,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        try {
            ChatMessageDto created = chatService.sendMessage(tripId, principal.getName(), request, photos);
            broadcastChatMessage(tripId, created);
        } catch (BusinessException ex) {
            redirectAttributes.addFlashAttribute("chatError", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/chat";
    }

    private void broadcastChatMessage(Long tripId, ChatMessageDto dto) {
        if (messagingTemplate != null && tripId != null && dto != null) {
            messagingTemplate.convertAndSend("/topic/trips/" + tripId + "/chat", dto);
        }
    }

    /**
     * Streams a chat image attachment securely for ACTIVE trip members only (GBR-07, DR-28).
     */
    @GetMapping("/trips/{tripId}/chat/files/{filename:.+}")
    @ResponseBody
    public ResponseEntity<Resource> serveChatAttachment(
            @PathVariable Long tripId,
            @PathVariable String filename,
            Principal principal) {
        Resource resource = chatService.loadChatAttachment(tripId, filename, principal.getName());
        MediaType mediaType = resolveImageMediaType(filename);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .body(resource);
    }

    private MediaType resolveImageMediaType(String filename) {
        if (filename == null) {
            return MediaType.IMAGE_JPEG;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleValidationExceptions(
            MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage()));
        String fallbackInvalid = messageSource != null
                ? messageSource.getMessage("validation.message.invalid", null, LocaleContextHolder.getLocale())
                : "Invalid message";
        String firstMsg = ex.getBindingResult().getFieldErrors().isEmpty()
                ? fallbackInvalid
                : ex.getBindingResult().getFieldErrors().get(0).getDefaultMessage();
        errors.putIfAbsent("error", firstMsg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errors);
    }

    @ExceptionHandler(BusinessException.class)
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleBusinessException(
            BusinessException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", ex.getMessage()));
    }
}
