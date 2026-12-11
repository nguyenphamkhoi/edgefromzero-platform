package com.edgefromzero.journal.setup.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SetupDetailsTest {

    private static SetupDetails details(String name, List<String> timeframes, List<String> rules) {
        return SetupDetails.of(name, null, timeframes, rules, List.of());
    }

    @Test
    void of_validFields_trimsTextsAndKeepsRuleOrder() {
        var details = SetupDetails.of(
                "  London breakout ",
                "  Range break at the open  ",
                List.of("H1", "m15"),
                List.of(" third ", "first", "second"),
                List.of(" Asian range ", "Volume"));

        assertThat(details.name()).isEqualTo("London breakout");
        assertThat(details.description()).isEqualTo("Range break at the open");
        assertThat(details.timeframes()).containsExactly(Timeframe.M15, Timeframe.H1);
        assertThat(details.rules()).containsExactly("third", "first", "second");
        assertThat(details.confluences()).containsExactly("Asian range", "Volume");
    }

    @Test
    void of_blankDescriptionAndNullLists_isNoDescriptionAndEmptyLists() {
        var details = SetupDetails.of("A", "   ", List.of("D1"), null, null);

        assertThat(details.description()).isNull();
        assertThat(details.rules()).isEmpty();
        assertThat(details.confluences()).isEmpty();
    }

    @Test
    void of_nameLimits_acceptsOneAndSixtyCharacters() {
        assertThat(details("x", List.of("H4"), List.of()).name()).isEqualTo("x");
        assertThat(details("n".repeat(60), List.of("H4"), List.of()).name()).hasSize(60);
    }

    @Test
    void of_nameBlankMissingOrTooLong_isRejected() {
        assertThatThrownBy(() -> details("   ", List.of("H4"), List.of()))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("name");
        assertThatThrownBy(() -> details(null, List.of("H4"), List.of())).isInstanceOf(SetupRejectedException.class);
        assertThatThrownBy(() -> details("n".repeat(61), List.of("H4"), List.of()))
                .isInstanceOf(SetupRejectedException.class);
    }

    @Test
    void of_descriptionOverTwoThousand_isRejected() {
        assertThat(SetupDetails.of("A", "d".repeat(2000), List.of("H1"), List.of(), List.of())
                        .description())
                .hasSize(2000);
        assertThatThrownBy(() -> SetupDetails.of("A", "d".repeat(2001), List.of("H1"), List.of(), List.of()))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("description");
    }

    @Test
    void of_noTimeframeDuplicateOrUnknown_isRejected() {
        assertThatThrownBy(() -> details("A", List.of(), List.of()))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("at least one");
        assertThatThrownBy(() -> details("A", null, List.of())).isInstanceOf(SetupRejectedException.class);
        assertThatThrownBy(() -> details("A", List.of("H1", "h1"), List.of()))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("repeat");
        assertThatThrownBy(() -> details("A", List.of("H2"), List.of()))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("M1 M5");
        assertThatThrownBy(() -> details("A", Collections.singletonList(null), List.of()))
                .isInstanceOf(SetupRejectedException.class);
    }

    @Test
    void of_everyTimeframe_isKeptShortestFirst() {
        var all = new ArrayList<>(
                Arrays.stream(Timeframe.values()).map(Enum::name).toList());
        Collections.reverse(all);

        assertThat(details("A", all, List.of()).timeframes()).containsExactly(Timeframe.values());
    }

    @Test
    void of_twentyRulesOfTwoHundred_isAccepted_moreOrLongerOrBlankIsRejected() {
        assertThat(details("A", List.of("H1"), Collections.nCopies(20, "r".repeat(200)))
                        .rules())
                .hasSize(20);
        assertThatThrownBy(() -> details("A", List.of("H1"), Collections.nCopies(21, "rule")))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("rules must hold at most 20");
        assertThatThrownBy(() -> details("A", List.of("H1"), List.of("r".repeat(201))))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("rules items");
        assertThatThrownBy(() -> details("A", List.of("H1"), List.of("ok", "  ")))
                .isInstanceOf(SetupRejectedException.class);
        assertThatThrownBy(() -> details("A", List.of("H1"), Collections.singletonList(null)))
                .isInstanceOf(SetupRejectedException.class);
    }

    @Test
    void of_confluenceLimits_twentyOfOneHundred_moreOrLongerIsRejected() {
        assertThat(SetupDetails.of("A", null, List.of("H1"), List.of(), Collections.nCopies(20, "c".repeat(100)))
                        .confluences())
                .hasSize(20);
        assertThatThrownBy(() -> SetupDetails.of("A", null, List.of("H1"), List.of(), Collections.nCopies(21, "c")))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("confluences");
        assertThatThrownBy(() -> SetupDetails.of("A", null, List.of("H1"), List.of(), List.of("c".repeat(101))))
                .isInstanceOf(SetupRejectedException.class)
                .hasMessageContaining("confluences items");
    }
}
