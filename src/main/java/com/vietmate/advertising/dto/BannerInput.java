package com.vietmate.advertising.dto;

import org.springframework.web.multipart.MultipartFile;

/** One banner of a campaign: title (at most 60 characters), link and image (BR-29). The image may be null on an edit. */
public record BannerInput(String title, String targetUrl, MultipartFile image) {

    public boolean isBlank() {
        return (title == null || title.isBlank()) && (targetUrl == null || targetUrl.isBlank()) && (image == null || image.isEmpty());
    }
}
