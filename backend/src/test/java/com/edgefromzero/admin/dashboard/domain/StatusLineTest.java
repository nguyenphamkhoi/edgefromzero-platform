package com.edgefromzero.admin.dashboard.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class StatusLineTest {

    private static final Instant AT = Instant.parse("2026-12-11T03:00:07Z");

    @Test
    void parse_okLineOfTheBackupJob_isOkWithTimeAndDetail() {
        var line = StatusLine.parse("2026-12-11T03:00:07Z backup ok daily/2026-12-11 db=12M uploads=3M\n", "backup");

        assertThat(line).isEqualTo(new StatusLine("ok", AT, "daily/2026-12-11 db=12M uploads=3M"));
    }

    @Test
    void parse_failedRestoreLine_isFailedWithTimeAndDetail() {
        var line = StatusLine.parse("2026-12-11T03:00:07Z restore failed counts differ", "restore");

        assertThat(line).isEqualTo(new StatusLine("failed", AT, "counts differ"));
    }

    @Test
    void parse_lineWithoutDetail_isOkWithNullDetail() {
        assertThat(StatusLine.parse("2026-12-11T03:00:07Z backup ok", "backup"))
                .isEqualTo(new StatusLine("ok", AT, null));
    }

    @Test
    void parse_absentOrEmptyOrBlank_isUnknown() {
        assertThat(StatusLine.parse(null, "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("", "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("   \t", "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void parse_garbage_isUnknownWithoutTimeOrDetail() {
        assertThat(StatusLine.parse("PGDMP\u0001\u0002 binary junk", "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("yesterday backup ok fine", "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("2026-12-11T03:00:07Z backup", "backup")).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("2026-12-11T03:00:07Z backup maybe x", "backup"))
                .isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void parse_wrongKindWord_isUnknown() {
        assertThat(StatusLine.parse("2026-12-11T03:00:07Z restore ok fine", "backup"))
                .isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(StatusLine.parse("2026-12-11T03:00:07Z backup ok fine", "restore"))
                .isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void parse_longDetail_isCutToTheMaximum() {
        var line = StatusLine.parse("2026-12-11T03:00:07Z backup ok " + "x".repeat(500), "backup");

        assertThat(line.detail()).hasSize(StatusLine.DETAIL_MAX);
    }
}
