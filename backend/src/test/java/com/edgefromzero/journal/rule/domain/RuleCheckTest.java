package com.edgefromzero.journal.rule.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.rule.domain.RuleCheck.Breach;
import com.edgefromzero.journal.rule.domain.RuleCheck.Entry;
import com.edgefromzero.journal.rule.domain.RuleCheck.OtherTrade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-13's rule check (decision 26) on hand-made Trade timelines, with the boundaries at N minutes and local midnight. */
class RuleCheckTest {

    private static final ZoneId HANOI = ZoneId.of("Asia/Ho_Chi_Minh");

    private static Instant at(String instant) {
        return Instant.parse(instant);
    }

    private static Entry entry(String openedAt) {
        return new Entry(new UUID(0, 1000), at(openedAt));
    }

    private static OtherTrade closed(String openedAt, String closedAt, String net) {
        return new OtherTrade(UUID.randomUUID(), at(openedAt), at(closedAt), new BigDecimal(net));
    }

    private static OtherTrade open(String openedAt) {
        return new OtherTrade(UUID.randomUUID(), at(openedAt), null, null);
    }

    // --- AFTER_LOSS

    @Test
    void check_entryLessThanNMinutesAfterALoss_breaksAfterLoss() {
        var check = new RuleCheck(30, 0, ZoneOffset.UTC);

        var breaches = check.check(
                entry("2026-12-01T10:29:59Z"), List.of(closed("2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", "-5")));

        assertThat(breaches).containsExactly(new Breach(Rule.AFTER_LOSS, 30));
    }

    @Test
    void check_entryExactlyNMinutesAfterALoss_isNoBreach() {
        var check = new RuleCheck(30, 0, ZoneOffset.UTC);

        var breaches = check.check(
                entry("2026-12-01T10:30:00Z"), List.of(closed("2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", "-5")));

        assertThat(breaches).isEmpty();
    }

    @Test
    void check_winBreakevenOpenOrLaterLoss_isNoBreach() {
        var check = new RuleCheck(30, 0, ZoneOffset.UTC);

        var breaches = check.check(
                entry("2026-12-01T10:10:00Z"),
                List.of(
                        closed("2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", "12.5"),
                        closed("2026-12-01T09:00:00Z", "2026-12-01T10:05:00Z", "0"),
                        open("2026-12-01T09:30:00Z"),
                        closed("2026-12-01T09:00:00Z", "2026-12-01T10:10:00Z", "-3"),
                        closed("2026-12-01T09:00:00Z", "2026-12-01T10:20:00Z", "-3")));

        assertThat(breaches).isEmpty();
    }

    @Test
    void check_theTradeItself_isNeverItsOwnLoss() {
        var check = new RuleCheck(30, 1, ZoneOffset.UTC);
        var entry = entry("2026-12-01T10:10:00Z");
        var itself =
                new OtherTrade(entry.tradeId(), entry.openedAt(), at("2026-12-01T10:00:00Z"), new BigDecimal("-1"));

        assertThat(check.check(entry, List.of(itself))).isEmpty();
    }

    @Test
    void check_afterLossOff_isNoBreach() {
        var check = new RuleCheck(0, 0, ZoneOffset.UTC);

        assertThat(check.check(
                        entry("2026-12-01T10:10:00Z"),
                        List.of(closed("2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", "-5"))))
                .isEmpty();
        assertThat(check.window(at("2026-12-01T10:10:00Z"))).isEqualTo(new RuleCheck.Window(null, null));
    }

    // --- MAX_PER_DAY

    @Test
    void check_fourthEntryOfTheDayWithLimitThree_breaksMaxPerDay() {
        var check = new RuleCheck(0, 3, ZoneOffset.UTC);
        var others = List.of(
                open("2026-12-01T08:00:00Z"),
                closed("2026-12-01T09:00:00Z", "2026-12-01T09:30:00Z", "-1"),
                open("2026-12-01T10:00:00Z"),
                open("2026-12-01T13:00:00Z"));

        assertThat(check.check(entry("2026-12-01T11:00:00Z"), others)).containsExactly(new Breach(Rule.MAX_PER_DAY, 3));
        assertThat(check.check(entry("2026-12-01T09:30:00Z"), others)).isEmpty();
    }

    @Test
    void check_localMidnightInHanoi_startsANewDay() {
        // Hanoi is UTC+7: local midnight of 2 December is 2026-12-01T17:00:00Z.
        var check = new RuleCheck(0, 1, HANOI);
        var lateOnTheFirst = List.of(open("2026-12-01T16:59:59Z"));
        var justAfterMidnight = List.of(open("2026-12-01T17:00:00Z"));

        assertThat(check.check(entry("2026-12-01T17:00:00Z"), lateOnTheFirst)).isEmpty();
        assertThat(check.check(entry("2026-12-01T17:30:00Z"), justAfterMidnight))
                .containsExactly(new Breach(Rule.MAX_PER_DAY, 1));
        assertThat(check.window(at("2026-12-01T17:30:00Z")).dayFrom()).isEqualTo(at("2026-12-01T17:00:00Z"));
    }

    @Test
    void check_sameDayInUtcButNotInHanoi_countsByTheLocalDay() {
        var utc = new RuleCheck(0, 1, ZoneOffset.UTC);
        var hanoi = new RuleCheck(0, 1, HANOI);
        var others = List.of(open("2026-12-01T10:00:00Z"));

        assertThat(utc.check(entry("2026-12-01T18:00:00Z"), others)).hasSize(1);
        assertThat(hanoi.check(entry("2026-12-01T18:00:00Z"), others)).isEmpty();
    }

    @Test
    void check_entriesAtTheSameInstant_orderedById() {
        var check = new RuleCheck(0, 1, ZoneOffset.UTC);
        var same = at("2026-12-01T10:00:00Z");
        var first = new Entry(new UUID(0, 1), same);
        var second = new Entry(new UUID(0, 2), same);

        assertThat(check.check(first, List.of(new OtherTrade(second.tradeId(), same, null, null))))
                .isEmpty();
        assertThat(check.check(second, List.of(new OtherTrade(first.tradeId(), same, null, null))))
                .containsExactly(new Breach(Rule.MAX_PER_DAY, 1));
    }

    @Test
    void check_bothRules_breaksBothAfterLossFirst() {
        var check = new RuleCheck(60, 1, ZoneOffset.UTC);
        var others = new ArrayList<OtherTrade>();
        others.add(closed("2026-12-01T09:00:00Z", "2026-12-01T09:30:00Z", "-20"));

        assertThat(check.check(entry("2026-12-01T10:00:00Z"), others))
                .containsExactly(new Breach(Rule.AFTER_LOSS, 60), new Breach(Rule.MAX_PER_DAY, 1));
        assertThat(check.window(at("2026-12-01T10:00:00Z")))
                .isEqualTo(new RuleCheck.Window(at("2026-12-01T00:00:00Z"), at("2026-12-01T09:00:00Z")));
    }

    @Test
    void ruleCheck_negativeLimit_isAProgrammingError() {
        assertThatThrownBy(() -> new RuleCheck(-1, 3, ZoneOffset.UTC)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ofNullable_namesBlankAndUnknown() {
        assertThat(Rule.ofNullable("AFTER_LOSS")).isEqualTo(Rule.AFTER_LOSS);
        assertThat(Rule.ofNullable(" MAX_PER_DAY ")).isEqualTo(Rule.MAX_PER_DAY);
        assertThat(Rule.ofNullable(" ")).isNull();
        assertThat(Rule.ofNullable(null)).isNull();
        assertThatThrownBy(() -> Rule.ofNullable("after_loss")).isInstanceOf(IllegalArgumentException.class);
    }
}
