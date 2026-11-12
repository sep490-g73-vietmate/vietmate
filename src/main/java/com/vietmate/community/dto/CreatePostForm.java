package com.vietmate.community.dto;

public class CreatePostForm {

    private String content;

    public CreatePostForm() {
    }

    public CreatePostForm(String content) {
        this.content = content;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}

