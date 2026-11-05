package com.vietmate.community.dto;

import jakarta.validation.constraints.Size;

public class SendMessageRequest {

    @Size(max = 1000, message = "{validation.message.content.max}")
    private String content;

    public SendMessageRequest() {
    }

    public SendMessageRequest(String content) {
        this.content = content;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}

