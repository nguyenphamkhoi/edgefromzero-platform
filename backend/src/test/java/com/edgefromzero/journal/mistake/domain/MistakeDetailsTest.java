package com.edgefromzero.journal.mistake.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MistakeDetailsTest {

    @Test
    void of_validFields_trimsTheName() {
        var details = MistakeDetails.of("RISK", "  Oversized  ");

        assertThat(details.group()).isEqualTo(MistakeGroup.RISK);
        assertThat(details.name()).isEqualTo("Oversized");
    }

    @Test
    void of_nameOfTwoAndSixtyCharacters_isAccepted() {
        assertThat(MistakeDetails.of("PLAN", "ab").name()).isEqualTo("ab");
        assertThat(MistakeDetails.of("PLAN", "x".repeat(60)).name()).hasSize(60);
    }

    @Test
    void of_nameTooShortAfterTrimming_isRejected() {
        assertThatThrownBy(() -> MistakeDetails.of("PLAN", "  a  "))
                .isInstanceOf(MistakeRejectedException.class)
                .hasMessageContaining("2 to 60");
    }

    @Test
    void of_nameTooLongOrMissing_isRejected() {
        assertThatThrownBy(() -> MistakeDetails.of("PLAN", "x".repeat(61)))
                .isInstanceOf(MistakeRejectedException.class);
        assertThatThrownBy(() -> MistakeDetails.of("PLAN", null)).isInstanceOf(MistakeRejectedException.class);
    }

    @Test
    void of_unknownGroup_isRejected() {
        assertThatThrownBy(() -> MistakeDetails.of("MINDSET", "Revenge trade"))
                .isInstanceOf(MistakeRejectedException.class)
                .hasMessageContaining("PLAN, EXECUTION, RISK or PSYCHOLOGY");
        assertThatThrownBy(() -> MistakeDetails.of(null, "Revenge trade")).isInstanceOf(MistakeRejectedException.class);
    }
}
