package com.edgefromzero.journal.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.trade.domain.Direction;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReportValuesTest {

    @Test
    void time_serverTimeWithOffset_isConvertedToUtc() {
        assertThat(ReportValues.time("Time", "2026.12.01 10:00:00", 120))
                .isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
        assertThat(ReportValues.time("Time", "2026.12.01 10:00", -300))
                .isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(ReportValues.time("Time", " 2026-12-01 10:00:30 ", 0))
                .isEqualTo(Instant.parse("2026-12-01T10:00:30Z"));
    }

    @Test
    void time_badOrEmpty_isRefusedNamingTheColumn() {
        assertThatThrownBy(() -> ReportValues.time("Time", "2026.02.30 10:00", 0))
                .isInstanceOf(RowRefusedException.class)
                .hasMessageContaining("Time \"2026.02.30 10:00\"");
        assertThatThrownBy(() -> ReportValues.time("The close time", " ", 0))
                .isInstanceOf(RowRefusedException.class)
                .hasMessage("The close time is empty.");
    }

    @Test
    void direction_buyAndSell_areLongAndShort_anythingElseIsRefused() {
        assertThat(ReportValues.direction("buy")).isEqualTo(Direction.LONG);
        assertThat(ReportValues.direction(" SELL ")).isEqualTo(Direction.SHORT);
        assertThatThrownBy(() -> ReportValues.direction("buy limit"))
                .isInstanceOf(RowRefusedException.class)
                .hasMessageContaining("\"buy limit\"");
        assertThatThrownBy(() -> ReportValues.direction(null)).isInstanceOf(RowRefusedException.class);
    }

    @Test
    void positionId_requiredAndAtMost64Characters() {
        assertThat(ReportValues.positionId(" 123 ")).isEqualTo("123");
        assertThatThrownBy(() -> ReportValues.positionId("")).hasMessage("The row has no position id.");
        assertThatThrownBy(() -> ReportValues.positionId("9".repeat(65))).isInstanceOf(RowRefusedException.class);
    }

    @Test
    void number_dropsSpaceThousandsSeparators() {
        assertThat(ReportValues.number("1 234.50")).isEqualTo("1234.50");
        assertThat(ReportValues.number("-1 234.50")).isEqualTo("-1234.50");
        assertThat(ReportValues.number("  ")).isNull();
        assertThat(ReportValues.number(null)).isNull();
    }

    @Test
    void level_zeroOrEmptyIsNone() {
        assertThat(ReportValues.level("0.00000")).isNull();
        assertThat(ReportValues.level("")).isNull();
        assertThat(ReportValues.level("1 990.00")).isEqualTo("1990.00");
        assertThat(ReportValues.level("abc")).isEqualTo("abc");
    }
}
