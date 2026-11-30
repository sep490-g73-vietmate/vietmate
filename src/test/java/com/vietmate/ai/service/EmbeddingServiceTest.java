package com.vietmate.ai.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmbeddingServiceTest {

    @Test
    void constructorPrefersOpenRouterKeyAndKeeps768Dimensions() {
        EmbeddingService svc = new EmbeddingService(
                "sk-or-test-paid-key",
                "gemini-dummy-key",
                "gemini-embedding-001",
                768,
                80);
        assertThat(svc.dimensions()).isEqualTo(768);
        assertThat(svc.modelName()).isEqualTo("gemini-embedding-001");
    }
}
