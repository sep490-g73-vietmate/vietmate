package com.vietmate.notification.dto;

public class NotificationRealtimeDto {
    private Long id;
    private String type;
    private String title;
    private String content;
    private String link;
    private long unreadCount;
    private String createdAt;

    public NotificationRealtimeDto() {
    }

    public NotificationRealtimeDto(Long id, String type, String title, String content, String link,
                                   long unreadCount, String createdAt) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.content = content;
        this.link = link;
        this.unreadCount = unreadCount;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getLink() {
        return link;
    }

    public void setLink(String link) {
        this.link = link;
    }

    public long getUnreadCount() {
        return unreadCount;
    }

    public void setUnreadCount(long unreadCount) {
        this.unreadCount = unreadCount;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}
