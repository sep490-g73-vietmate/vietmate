package com.vietmate.community.service;

import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.ChatRoomViewDto;
import com.vietmate.community.dto.SendMessageRequest;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface ChatService {

    /**
     * Loads historical messages for ACTIVE trip members (UC068, GBR-07, GBR-09, DR-28).
     *
     * @param tripId           the trip id
     * @param currentUserEmail email of the authenticated user
     * @return chronological list of visible messages
     */
    List<ChatMessageDto> getMessageHistory(Long tripId, String currentUserEmail);

    /**
     * Loads trip header & active member metadata for the SCR-26 Group Chat screen (UC068).
     */
    default ChatRoomViewDto getChatRoomView(Long tripId, String currentUserEmail) {
        return null;
    }

    /**
     * Sends a text message (up to 1,000 characters) and/or photos (up to 5 images, max 5MB each)
     * by an ACTIVE trip member (UC069, GBR-07, GBR-08, DR-28, DR-29).
     *
     * @param tripId           the trip id
     * @param currentUserEmail email of the authenticated user
     * @param request          text content request
     * @param photos           optional photos (up to 5)
     * @return the created message DTO
     */
    ChatMessageDto sendMessage(Long tripId, String currentUserEmail, SendMessageRequest request, List<MultipartFile> photos);

    /**
     * Loads a stored chat image attachment for an ACTIVE trip member (GBR-07, DR-28).
     */
    default Resource loadChatAttachment(Long tripId, String filename, String currentUserEmail) {
        throw new UnsupportedOperationException("Chat attachment loading is not configured.");
    }
}
