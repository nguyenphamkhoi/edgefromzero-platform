package com.edgefromzero.journal.mistake.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChosenMistakeTest {

    @Test
    void of_costWithFourDecimals_isKept() {
        var choice = ChosenMistake.of(UUID.randomUUID(), "1.2345");

        assertThat(choice.costR()).isEqualByComparingTo("1.2345");
    }

    @Test
    void of_noCostOrBlank_isNull() {
        assertThat(ChosenMistake.of(UUID.randomUUID(), null).costR()).isNull();
        assertThat(ChosenMistake.of(UUID.randomUUID(), " ").costR()).isNull();
    }

    @Test
    void of_zeroAndHundred_areTheBounds() {
        assertThat(ChosenMistake.of(UUID.randomUUID(), "0").costR()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(ChosenMistake.of(UUID.randomUUID(), "100.0000").costR()).isEqualByComparingTo("100");
    }

    @Test
    void of_costOutOfRangeOrTooPrecise_isRejected() {
        var id = UUID.randomUUID();

        assertThatThrownBy(() -> ChosenMistake.of(id, "100.0001")).isInstanceOf(MistakeRejectedException.class);
        assertThatThrownBy(() -> ChosenMistake.of(id, "-0.5")).isInstanceOf(MistakeRejectedException.class);
        assertThatThrownBy(() -> ChosenMistake.of(id, "0.12345"))
                .isInstanceOf(MistakeRejectedException.class)
                .hasMessageContaining("4 decimals");
        assertThatThrownBy(() -> ChosenMistake.of(id, "1e2")).isInstanceOf(MistakeRejectedException.class);
    }

    @Test
    void of_missingId_isRejected() {
        assertThatThrownBy(() -> ChosenMistake.of(null, "1")).isInstanceOf(MistakeRejectedException.class);
    }

    @Test
    void checked_twentyDistinct_areKept_twentyOneOrADuplicate_areRejected() {
        var twenty = new ArrayList<ChosenMistake>();
        for (var i = 0; i < 20; i++) {
            twenty.add(ChosenMistake.of(UUID.randomUUID(), null));
        }
        assertThat(ChosenMistake.checked(twenty)).hasSize(20);

        var twentyOne = new ArrayList<>(twenty);
        twentyOne.add(ChosenMistake.of(UUID.randomUUID(), null));
        assertThatThrownBy(() -> ChosenMistake.checked(twentyOne)).isInstanceOf(MistakeRejectedException.class);

        var id = UUID.randomUUID();
        assertThatThrownBy(() -> ChosenMistake.checked(List.of(ChosenMistake.of(id, "1"), ChosenMistake.of(id, "2"))))
                .isInstanceOf(MistakeRejectedException.class)
                .hasMessageContaining("once");
    }
}
