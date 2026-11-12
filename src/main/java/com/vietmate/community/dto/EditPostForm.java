package com.vietmate.community.dto;

public class EditPostForm {

    private String content;

    public EditPostForm() {
    }

    public EditPostForm(String content) {
        this.content = content;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}

