package com.vietmate.itinerary.service.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InterestTextTest {

    @Test
    void jsonArrayBecomesPlainText() {
        assertThat(InterestText.plain("[\"Leo núi\",\"Chụp ảnh\"]")).isEqualTo("Leo núi, Chụp ảnh");
    }

    @Test
    void typedTextStaysTheSame() {
        assertThat(InterestText.plain("ẩm thực, chụp ảnh")).isEqualTo("ẩm thực, chụp ảnh");
        assertThat(InterestText.plain(null)).isNull();
    }
}
