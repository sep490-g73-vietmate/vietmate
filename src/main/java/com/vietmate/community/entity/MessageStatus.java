package com.vietmate.community.entity;

/**
 * Moderation status of a group chat message (database/vietmate.sql chk_messages_status).
 * VISIBLE by default, HIDDEN when reported and reviewed by Admin (UC128, GBR-10).
 */
public enum MessageStatus {
    VISIBLE,
    HIDDEN
}

