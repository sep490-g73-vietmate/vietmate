package com.vietmate.community.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class ChatMessageDto {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy");

    private Long id;
    private Long tripId;
    private Long senderId;
    private String senderName;
    private String senderAvatar;
    private String content;
    private List<String> imageUrls = new ArrayList<>();
    private LocalDateTime createdAt;
    private String formattedTime;
    private boolean isMe;
    private String senderEmail;

    public ChatMessageDto() {
    }

    public ChatMessageDto(Long id, Long tripId, Long senderId, String senderName, String senderAvatar,
                          String content, List<String> imageUrls, LocalDateTime createdAt, boolean isMe) {
        this.id = id;
        this.tripId = tripId;
        this.senderId = senderId;
        this.senderName = senderName;
        this.senderAvatar = senderAvatar;
        this.content = content;
        if (imageUrls != null) {
            this.imageUrls = imageUrls;
        }
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
        this.isMe = isMe;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTripId() {
        return tripId;
    }

    public void setTripId(Long tripId) {
        this.tripId = tripId;
    }

    public Long getSenderId() {
        return senderId;
    }

    public void setSenderId(Long senderId) {
        this.senderId = senderId;
    }

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public String getSenderAvatar() {
        return senderAvatar;
    }

    public void setSenderAvatar(String senderAvatar) {
        this.senderAvatar = senderAvatar;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public List<String> getImageUrls() {
        return imageUrls;
    }

    public void setImageUrls(List<String> imageUrls) {
        this.imageUrls = imageUrls != null ? imageUrls : new ArrayList<>();
    }

    public List<String> getDisplayImageUrls() {
        if (imageUrls == null || imageUrls.isEmpty()) {
            return List.of();
        }
        List<String> resolved = new ArrayList<>(imageUrls.size());
        for (String raw : imageUrls) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String trimmed = raw.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("/")) {
                resolved.add(trimmed);
            } else {
                int slashIdx = trimmed.lastIndexOf('/');
                String fileName = slashIdx >= 0 ? trimmed.substring(slashIdx + 1) : trimmed;
                Long targetTripId = tripId != null ? tripId : 0L;
                resolved.add("/trips/" + targetTripId + "/chat/files/" + fileName);
            }
        }
        return resolved;
    }

    public String getSenderInitials() {
        return computeInitials(senderName);
    }

    public String getFormattedDateTime() {
        return createdAt != null ? createdAt.format(DATE_TIME_FORMATTER) : formattedTime;
    }

    public static String computeInitials(String name) {
        if (name == null || name.isBlank()) {
            return "TV";
        }
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        String first = parts[0].substring(0, 1);
        String last = parts[parts.length - 1].substring(0, 1);
        return (first + last).toUpperCase();
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
        this.formattedTime = createdAt != null ? createdAt.format(TIME_FORMATTER) : "";
    }

    public String getFormattedTime() {
        return formattedTime;
    }

    public void setFormattedTime(String formattedTime) {
        this.formattedTime = formattedTime;
    }

    public boolean isMe() {
        return isMe;
    }

    public void setMe(boolean me) {
        isMe = me;
    }

    public String getSenderEmail() {
        return senderEmail;
    }

    public void setSenderEmail(String senderEmail) {
        this.senderEmail = senderEmail;
    }
}
