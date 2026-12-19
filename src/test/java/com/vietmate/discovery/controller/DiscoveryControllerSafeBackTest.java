package com.vietmate.discovery.controller;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The favourite button returns to a page of this site only (no open redirect). */
class DiscoveryControllerSafeBackTest {

    @Test
    void onlyLocalPathsAreFollowed() {
        assertThat(DiscoveryController.safeBack("/favorites", "/x")).isEqualTo("/favorites");
        assertThat(DiscoveryController.safeBack("//evil.com", "/x")).isEqualTo("/x");
        assertThat(DiscoveryController.safeBack("https://evil.com", "/x")).isEqualTo("/x");
        assertThat(DiscoveryController.safeBack("/\\evil.com", "/x")).isEqualTo("/x");
        assertThat(DiscoveryController.safeBack(null, "/x")).isEqualTo("/x");
    }
}
