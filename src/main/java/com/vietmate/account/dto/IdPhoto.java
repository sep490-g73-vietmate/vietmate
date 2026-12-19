package com.vietmate.account.dto;

import org.springframework.core.io.Resource;

/** An ID card or portrait photo sent only to the Admin (GBR-17). */
public record IdPhoto(Resource resource, String contentType) {
}
