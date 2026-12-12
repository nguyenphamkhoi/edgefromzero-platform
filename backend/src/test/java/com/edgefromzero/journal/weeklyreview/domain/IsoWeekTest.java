package com.edgefromzero.journal.weeklyreview.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class IsoWeekTest {

    private static final ZoneId LOS_ANGELES = ZoneId.of("America/Los_Angeles");
    private static final ZoneId HO_CHI_MINH = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    void parse_wellFormedWeek_roundTrips() {
        assertThat(IsoWeek.parse("2026-W50")).contains(new IsoWeek(2026, 50));
        assertThat(new IsoWeek(2027, 1)).hasToString("2027-W01");
    }

    @Test
    void parse_malformedOrMissingWeek_isEmpty() {
        assertThat(IsoWeek.parse(null)).isEmpty();
        assertThat(IsoWeek.parse("2026-50")).isEmpty();
        assertThat(IsoWeek.parse("2026-W5")).isEmpty();
        assertThat(IsoWeek.parse("2026-W00")).isEmpty();
        assertThat(IsoWeek.parse("2026-w50")).isEmpty();
        assertThat(IsoWeek.parse("0999-W01")).isEmpty();
        assertThat(IsoWeek.parse("2027-W53")).isEmpty(); // 2027 has 52 weeks
    }

    @Test
    void constructor_weekTheYearDoesNotHave_isRefused() {
        assertThatThrownBy(() -> new IsoWeek(2027, 53)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IsoWeek(2026, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IsoWeek(99, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void weeksIn_longAndShortYears() {
        assertThat(IsoWeek.weeksIn(2026)).isEqualTo(53);
        assertThat(IsoWeek.weeksIn(2027)).isEqualTo(52);
        assertThat(IsoWeek.weeksIn(2020)).isEqualTo(53);
    }

    @Test
    void bounds_acrossTheYearChange_runMondayToMonday() {
        var w53 = new IsoWeek(2026, 53);

        assertThat(w53.monday()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(w53.start(ZoneOffset.UTC)).isEqualTo(Instant.parse("2026-12-28T00:00:00Z"));
        assertThat(w53.end(ZoneOffset.UTC)).isEqualTo(Instant.parse("2027-01-04T00:00:00Z"));
        assertThat(IsoWeek.of(LocalDate.of(2027, 1, 3))).isEqualTo(w53);
        assertThat(IsoWeek.of(LocalDate.of(2027, 1, 4))).isEqualTo(new IsoWeek(2027, 1));
        assertThat(new IsoWeek(2027, 1).previous()).isEqualTo(w53);
        assertThat(w53.previous()).isEqualTo(new IsoWeek(2026, 52));
    }

    @Test
    void bounds_inTheMembersZone_areLocalMidnights() {
        var week = new IsoWeek(2026, 50); // 7 to 14 December 2026

        assertThat(week.start(LOS_ANGELES)).isEqualTo(Instant.parse("2026-12-07T08:00:00Z"));
        assertThat(week.end(LOS_ANGELES)).isEqualTo(Instant.parse("2026-12-14T08:00:00Z"));
        assertThat(week.start(HO_CHI_MINH)).isEqualTo(Instant.parse("2026-12-06T17:00:00Z"));
        assertThat(week.end(HO_CHI_MINH)).isEqualTo(Instant.parse("2026-12-13T17:00:00Z"));
    }

    @Test
    void bounds_overADaylightSavingChange_lastOneHourLess() {
        var week = new IsoWeek(2026, 10); // 2 to 9 March 2026; Los Angeles springs forward on 8 March

        assertThat(week.start(LOS_ANGELES)).isEqualTo(Instant.parse("2026-03-02T08:00:00Z"));
        assertThat(week.end(LOS_ANGELES)).isEqualTo(Instant.parse("2026-03-09T07:00:00Z"));
    }

    @Test
    void at_sameInstant_fallsInTheWeekOfTheMembersLocalDay() {
        var sundayEveningInLosAngeles = Instant.parse("2026-12-14T03:00:00Z"); // Monday 03:00 UTC

        assertThat(IsoWeek.at(sundayEveningInLosAngeles, LOS_ANGELES)).isEqualTo(new IsoWeek(2026, 50));
        assertThat(IsoWeek.at(sundayEveningInLosAngeles, ZoneOffset.UTC)).isEqualTo(new IsoWeek(2026, 51));
    }

    @Test
    void dueAt_beforeLocalMonday0600_isEmpty_afterIsThePreviousWeek() {
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-14T05:59:59Z"), ZoneOffset.UTC))
                .isEmpty();
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-14T06:00:00Z"), ZoneOffset.UTC))
                .contains(new IsoWeek(2026, 50));
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-20T23:00:00Z"), ZoneOffset.UTC))
                .contains(new IsoWeek(2026, 50));
    }

    @Test
    void dueAt_inLosAngelesAndHoChiMinh_followsTheLocalMonday() {
        // Monday 06:00 in Ho Chi Minh City is Sunday 23:00 UTC; in Los Angeles it is Monday 14:00 UTC.
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-13T22:59:00Z"), HO_CHI_MINH))
                .isEmpty();
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-13T23:00:00Z"), HO_CHI_MINH))
                .contains(new IsoWeek(2026, 50));
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-14T13:59:00Z"), LOS_ANGELES))
                .isEmpty();
        assertThat(IsoWeek.dueAt(Instant.parse("2026-12-14T14:00:00Z"), LOS_ANGELES))
                .contains(new IsoWeek(2026, 50));
    }

    @Test
    void dueAt_firstMondayOf2027_isWeek53Of2026() {
        assertThat(IsoWeek.dueAt(Instant.parse("2027-01-04T06:00:00Z"), ZoneOffset.UTC))
                .contains(new IsoWeek(2026, 53));
    }

    @Test
    void endedAt_isTrueFromTheNextLocalMonday() {
        var week = new IsoWeek(2026, 50);

        assertThat(week.endedAt(Instant.parse("2026-12-14T07:59:59Z"), LOS_ANGELES))
                .isFalse();
        assertThat(week.endedAt(Instant.parse("2026-12-14T08:00:00Z"), LOS_ANGELES))
                .isTrue();
    }

    @Test
    void compareTo_ordersByYearThenWeek() {
        assertThat(new IsoWeek(2026, 53)).isLessThan(new IsoWeek(2027, 1));
        assertThat(new IsoWeek(2026, 2)).isGreaterThan(new IsoWeek(2026, 1));
        assertThat(new IsoWeek(2026, 2)).isEqualByComparingTo(new IsoWeek(2026, 2));
    }
}
