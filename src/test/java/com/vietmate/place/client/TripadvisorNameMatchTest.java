package com.vietmate.place.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Tripadvisor search only answers plain spellings, and the first hit is not always the same place. */
class TripadvisorNameMatchTest {

    @Test
    void vietnameseMarksAreRemovedBeforeSearching() {
        assertThat(TripadvisorTerraClient.fold("Đà Nẵng")).isEqualTo("Da Nang");
        assertThat(TripadvisorTerraClient.fold("Phở 29")).isEqualTo("Pho 29");
        assertThat(TripadvisorTerraClient.fold("Cột cờ Lũng Cú")).isEqualTo("Cot co Lung Cu");
    }

    @Test
    void onlyTheSamePlaceIsAccepted() {
        assertThat(TripadvisorTerraClient.sameName("Phở 29", "Pho 29")).isTrue();
        assertThat(TripadvisorTerraClient.sameName("Hoang Linh", "Hoang Linh Hotel")).isTrue();
        assertThat(TripadvisorTerraClient.sameName("Dinh Bảo Đại", "RedDoorz Premium near Dinh III Bao Dai")).isFalse();
        assertThat(TripadvisorTerraClient.sameName("Novotel", "Novotel Danang Premier Han River Spa")).isFalse();
        assertThat(TripadvisorTerraClient.sameName("Khách sạn", "Hotel")).isFalse();
    }
}
