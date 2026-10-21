package com.vietmate.ai.client;

/** Supplies an OAuth access token for Vertex AI (replaced by a fake in unit tests). */
public interface AccessTokenProvider {

    String accessToken();
}
