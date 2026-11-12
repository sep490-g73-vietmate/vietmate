package com.vietmate.community.entity;

/**
 * Moderation status of a group post or comment (database/vietmate.sql chk_posts_status, chk_comments_status).
 * VISIBLE by default, HIDDEN when hidden by Admin moderation (DR-19).
 */
public enum PostStatus {
    VISIBLE,
    HIDDEN
}

