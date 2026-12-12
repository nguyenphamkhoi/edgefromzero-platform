package com.edgefromzero.journal.mistake.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.mistake.FakeMistakeStore;
import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class MyMistakesTest {

    private final FakeMistakeStore store = new FakeMistakeStore();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T09:00:00Z"), ZoneOffset.UTC);
    private final MyMistakes mistakes = new MyMistakes(store, new MistakeDefaults(store), clock);
    private final UUID ada = UUID.randomUUID();

    private static void fails(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(code));
    }

    @Test
    void listMyMistakes_firstRead_copiesTheFourteenDefaultsOnce_byGroupThenName() {
        var first = mistakes.listMyMistakes(ada, false);
        var second = mistakes.listMyMistakes(ada, false);

        assertThat(first).hasSize(14).allSatisfy(m -> assertThat(m.isDefault()).isTrue());
        assertThat(second)
                .extracting(MistakeView::id)
                .containsExactlyElementsOf(first.stream().map(MistakeView::id).toList());
        assertThat(first).extracting(MistakeView::group).isSorted();
        assertThat(first.subList(0, 3))
                .extracting(MistakeView::name)
                .containsExactly(
                        "Ignored the higher-timeframe context", "No invalidation defined", "Traded outside my setups");
    }

    @Test
    void listMyMistakes_customNameOfADefaultCreatedFirst_skipsThatDefault() {
        mistakes.createMistake(ada, "RISK", "oversized");

        var list = mistakes.listMyMistakes(ada, false);

        assertThat(list).hasSize(14);
        assertThat(list)
                .filteredOn(m -> m.name().equalsIgnoreCase("oversized"))
                .singleElement()
                .satisfies(m -> assertThat(m.isDefault()).isFalse());
    }

    @Test
    void listMyMistakes_retiredOnesOnlyWhenAsked() {
        var view = mistakes.createMistake(ada, "PLAN", "No plan");
        mistakes.updateMistake(ada, view.id(), "PLAN", "No plan", true);

        assertThat(mistakes.listMyMistakes(ada, false))
                .extracting(MistakeView::id)
                .doesNotContain(view.id());
        assertThat(mistakes.listMyMistakes(ada, true))
                .extracting(MistakeView::id)
                .contains(view.id());
    }

    @Test
    void createMistake_valid_isActiveCustom() {
        var view = mistakes.createMistake(ada, "PSYCHOLOGY", "  Tilted  ");

        assertThat(view.name()).isEqualTo("Tilted");
        assertThat(view.group()).isEqualTo(MistakeGroup.PSYCHOLOGY);
        assertThat(view.isDefault()).isFalse();
        assertThat(view.retired()).isFalse();
        assertThat(view.tradeCount()).isZero();
    }

    @Test
    void createMistake_invalidOrTakenName_isRefused() {
        mistakes.createMistake(ada, "PLAN", "No plan");

        fails(() -> mistakes.createMistake(ada, "PLAN", "x"), CommonErrorCode.VALIDATION_FAILED);
        fails(() -> mistakes.createMistake(ada, "OTHER", "Valid name"), CommonErrorCode.VALIDATION_FAILED);
        fails(() -> mistakes.createMistake(ada, "RISK", "NO PLAN"), MistakeErrorCode.MISTAKE_NAME_TAKEN);
        assertThat(mistakes.createMistake(UUID.randomUUID(), "PLAN", "No plan").name())
                .isEqualTo("No plan");
    }

    @Test
    void createMistake_atTheLimit_isRefused() {
        for (var i = 0; i < MyMistakes.MAX_MISTAKES; i++) {
            mistakes.createMistake(ada, "PLAN", "Mistake " + i);
        }

        fails(() -> mistakes.createMistake(ada, "PLAN", "One more"), MistakeErrorCode.MISTAKE_LIMIT_REACHED);
    }

    @Test
    void updateMistake_renamesRegroupsAndRetires_aDefaultToo() {
        var oversized = mistakes.listMyMistakes(ada, false).stream()
                .filter(m -> m.name().equals("Oversized"))
                .findFirst()
                .orElseThrow();

        var view = mistakes.updateMistake(ada, oversized.id(), "PSYCHOLOGY", "Too big", true);

        assertThat(view.name()).isEqualTo("Too big");
        assertThat(view.group()).isEqualTo(MistakeGroup.PSYCHOLOGY);
        assertThat(view.retired()).isTrue();
        assertThat(view.isDefault()).isTrue();
        assertThat(mistakes.updateMistake(ada, oversized.id(), "PSYCHOLOGY", "Too big", false)
                        .retired())
                .isFalse();
    }

    @Test
    void updateMistake_unchanged_answersTheStoredOne() {
        var view = mistakes.createMistake(ada, "PLAN", "No plan");

        assertThat(mistakes.updateMistake(ada, view.id(), "PLAN", "No plan", false))
                .isEqualTo(view);
    }

    @Test
    void updateMistake_anotherMembersOrUnknown_isNotFound_takenNameConflicts() {
        var first = mistakes.createMistake(ada, "PLAN", "No plan");
        var second = mistakes.createMistake(ada, "PLAN", "Second");

        fails(
                () -> mistakes.updateMistake(UUID.randomUUID(), first.id(), "PLAN", "x y", false),
                MistakeErrorCode.MISTAKE_NOT_FOUND);
        fails(
                () -> mistakes.updateMistake(ada, UUID.randomUUID(), "PLAN", "x y", false),
                MistakeErrorCode.MISTAKE_NOT_FOUND);
        fails(
                () -> mistakes.updateMistake(ada, second.id(), "PLAN", "no PLAN", false),
                MistakeErrorCode.MISTAKE_NAME_TAKEN);
        fails(() -> mistakes.updateMistake(ada, second.id(), "PLAN", "", false), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void mergeMistake_movesTheTrades_addsCosts_andRetiresTheSource() {
        var source = mistakes.createMistake(ada, "EXECUTION", "Exited early");
        var target = mistakes.createMistake(ada, "EXECUTION", "Early exit");
        var both = UUID.randomUUID();
        var bothNull = UUID.randomUUID();
        var onlySource = UUID.randomUUID();
        var oneNull = UUID.randomUUID();
        var capped = UUID.randomUUID();
        for (var trade : List.of(both, bothNull, onlySource, oneNull, capped)) {
            store.addTrade(ada, trade);
        }
        store.replace(
                ada,
                both,
                List.of(ChosenMistake.of(source.id(), "0.5"), ChosenMistake.of(target.id(), "1.25")),
                clock.instant());
        store.replace(
                ada,
                bothNull,
                List.of(ChosenMistake.of(source.id(), null), ChosenMistake.of(target.id(), null)),
                clock.instant());
        store.replace(ada, onlySource, List.of(ChosenMistake.of(source.id(), "2")), clock.instant());
        store.replace(
                ada,
                oneNull,
                List.of(ChosenMistake.of(source.id(), null), ChosenMistake.of(target.id(), "3")),
                clock.instant());
        store.replace(
                ada,
                capped,
                List.of(ChosenMistake.of(source.id(), "60"), ChosenMistake.of(target.id(), "70")),
                clock.instant());

        var result = mistakes.mergeMistake(ada, source.id(), target.id());

        assertThat(result.movedTrades()).isEqualTo(5);
        assertThat(store.costOn(both, target.id())).isEqualByComparingTo("1.75");
        assertThat(store.costOn(bothNull, target.id())).isNull();
        assertThat(store.costOn(onlySource, target.id())).isEqualByComparingTo("2");
        assertThat(store.costOn(oneNull, target.id())).isEqualByComparingTo("3");
        assertThat(store.costOn(capped, target.id())).isEqualByComparingTo("100");
        assertThat(store.has(both, source.id())).isFalse();
        var merged = mistakes.listMyMistakes(ada, true).stream()
                .filter(m -> m.id().equals(source.id()))
                .findFirst()
                .orElseThrow();
        assertThat(merged.retired()).isTrue();
        assertThat(merged.mergedIntoId()).isEqualTo(target.id());
        assertThat(merged.tradeCount()).isZero();
        fails(
                () -> mistakes.updateMistake(ada, source.id(), "EXECUTION", "Exited early", false),
                MistakeErrorCode.MISTAKE_MERGED);
    }

    @Test
    void mergeMistake_invalidPairs_areRefused() {
        var source = mistakes.createMistake(ada, "PLAN", "First one");
        var retired = mistakes.createMistake(ada, "PLAN", "Retired one");
        mistakes.updateMistake(ada, retired.id(), "PLAN", "Retired one", true);
        var foreign = mistakes.createMistake(UUID.randomUUID(), "PLAN", "Foreign");

        fails(() -> mistakes.mergeMistake(ada, source.id(), source.id()), MistakeErrorCode.MISTAKE_MERGE_INVALID);
        fails(() -> mistakes.mergeMistake(ada, source.id(), retired.id()), MistakeErrorCode.MISTAKE_MERGE_INVALID);
        fails(() -> mistakes.mergeMistake(ada, retired.id(), source.id()), MistakeErrorCode.MISTAKE_MERGE_INVALID);
        fails(() -> mistakes.mergeMistake(ada, source.id(), foreign.id()), MistakeErrorCode.MISTAKE_NOT_FOUND);
        fails(() -> mistakes.mergeMistake(ada, foreign.id(), source.id()), MistakeErrorCode.MISTAKE_NOT_FOUND);
    }
}
