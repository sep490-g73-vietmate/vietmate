package com.vietmate.account.dto;

import org.springframework.web.multipart.MultipartFile;

public class IdVerificationRequest {

    private MultipartFile idCardImage;
    private MultipartFile portraitImage;

    public IdVerificationRequest() {
    }

    public MultipartFile getIdCardImage() {
        return idCardImage;
    }

    public void setIdCardImage(MultipartFile idCardImage) {
        this.idCardImage = idCardImage;
    }

    public MultipartFile getPortraitImage() {
        return portraitImage;
    }

    public void setPortraitImage(MultipartFile portraitImage) {
        this.portraitImage = portraitImage;
    }
}

