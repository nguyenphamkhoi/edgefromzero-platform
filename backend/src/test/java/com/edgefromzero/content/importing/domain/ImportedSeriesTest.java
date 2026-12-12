package com.edgefromzero.content.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.content.series.domain.SeriesStatus;
import org.junit.jupiter.api.Test;

class ImportedSeriesTest {

    @Test
    void parse_fullFile_mapsTitleDescriptionAndStatus() {
        var parsed = ImportedSeries.parse(
                "trading-basics", "title: Trading basics\ndescription: From zero.\nstatus: completed\norder: 3\n");

        assertThat(parsed.title()).isEqualTo("Trading basics");
        assertThat(parsed.description()).isEqualTo("From zero.");
        assertThat(parsed.status()).isEqualTo(SeriesStatus.COMPLETED);
        assertThat(parsed.warnings()).containsExactly("Unknown series key 'order' is ignored.");
    }

    @Test
    void parse_withoutStatusOrDescription_isOngoingAndEmpty() {
        var parsed = ImportedSeries.parse("basics", "title: Basics\n");

        assertThat(parsed.status()).isEqualTo(SeriesStatus.ONGOING);
        assertThat(parsed.description()).isEmpty();
    }

    @Test
    void parse_brokenFields_areRefusedNamingThem() {
        assertThatThrownBy(() -> ImportedSeries.parse("basics", "description: x\n"))
                .isInstanceOf(ImportRefusedException.class)
                .hasMessageContaining("title");
        assertThatThrownBy(() -> ImportedSeries.parse("basics", "title: " + "x".repeat(121) + "\n"))
                .hasMessageContaining("title must be at most 120");
        assertThatThrownBy(() -> ImportedSeries.parse("basics", "title: B\nstatus: paused\n"))
                .hasMessageContaining("status must be ongoing or completed");
        assertThatThrownBy(() -> ImportedSeries.parse("Not A Slug", "title: B\n"))
                .hasMessageContaining("slug");
        assertThatThrownBy(() -> ImportedSeries.parse(null, "title: B\n")).hasMessageContaining("slug");
        assertThatThrownBy(() -> ImportedSeries.parse("basics", "title: [a]\n"))
                .hasMessageContaining("title must be text");
        assertThatThrownBy(() -> ImportedSeries.parse("basics", "x".repeat(ImportedSeries.MAX_LENGTH + 1)))
                .hasMessageContaining("20000");
    }
}
