package com.edgefromzero.journal.trade.domain;

import static com.edgefromzero.journal.trade.domain.TradeResultsTest.XAUUSD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The states of decision 9 and the recomputation of decision 8 through the aggregate's methods. */
class TradeTest {

    private static final Instant ENTRY = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static TradeTerms terms(PlannedLevels planned) {
        return new TradeTerms(
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                Direction.LONG,
                null,
                planned,
                d("-5"),
                d("-1"),
                List.of("breakout"));
    }

    private static TradeTerms terms() {
        return terms(PlannedLevels.NONE);
    }

    private static PlannedLevels plan() {
        return new PlannedLevels(d("2000.00"), d("1990.00"), d("2030.00"), d("2"));
    }

    private static Execution execution(String size) {
        return new Execution(ENTRY, d("2000.00"), d(size), d("1990.00"), d("2030.00"), null, null);
    }

    private static ExitDraft exit(int minutes, String price, String size) {
        return new ExitDraft(ENTRY.plusSeconds(60L * minutes), d(price), d(size), null);
    }

    private static Trade entered(String size, ExitDraft... exits) {
        return Trade.enter(UUID.randomUUID(), UUID.randomUUID(), terms(), execution(size), List.of(exits), XAUUSD, NOW);
    }

    @Test
    void plan_withEntrySlAndSize_isPlannedWithoutFigures() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        assertThat(trade.status()).isEqualTo(TradeStatus.PLANNED);
        assertThat(trade.execution()).isNull();
        assertThat(trade.figures()).isEqualTo(TradeFigures.NONE);
        assertThat(trade.source()).isEqualTo(TradeSource.MANUAL);
        assertThat(trade.durationSeconds()).isNull();
    }

    @Test
    void plan_withoutPlannedSl_isRejected() {
        var planned = new PlannedLevels(d("2000"), null, null, d("1"));

        assertThatThrownBy(() -> Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(planned), NOW))
                .isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void enter_partialExits_isOpenWithoutResultsYet() {
        var trade = entered("2", exit(30, "2010.00", "1"));

        assertThat(trade.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(trade.closedAt()).isNull();
        assertThat(trade.exits()).singleElement().satisfies(exit -> {
            assertThat(exit.result()).isEqualByComparingTo("1000");
            assertThat(exit.resultEntered()).isFalse();
        });
        assertThat(trade.figures().netResult()).isNull();
        assertThat(trade.figures().initialRisk()).isEqualByComparingTo("2000");
    }

    @Test
    void enter_exitsAddingUpToTheSize_isClosedAtTheLatestExit() {
        var trade = entered("2", exit(90, "1995.00", "1"), exit(30, "2010.00", "1"));

        assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(trade.closedAt()).isEqualTo(ENTRY.plusSeconds(90 * 60));
        assertThat(trade.exits()).extracting(Exit::exitedAt).isSorted();
        assertThat(trade.figures().grossResult()).isEqualByComparingTo("500"); // 1000 − 500
        assertThat(trade.figures().netResult()).isEqualByComparingTo("494"); // − 5 − 1
        assertThat(trade.figures().rMultiple()).isEqualByComparingTo("0.25"); // (10 − 5) / (10 × 2)
        assertThat(trade.durationSeconds()).isEqualTo(90 * 60L);
    }

    @Test
    void enter_exitWithItsOwnResult_keepsIt() {
        var typed = new ExitDraft(ENTRY.plusSeconds(60), d("2010.00"), d("1"), d("987.65"));

        var trade =
                Trade.enter(UUID.randomUUID(), UUID.randomUUID(), terms(), execution("1"), List.of(typed), XAUUSD, NOW);

        assertThat(trade.exits().get(0).result()).isEqualByComparingTo("987.65");
        assertThat(trade.exits().get(0).resultEntered()).isTrue();
        assertThat(trade.figures().grossResult()).isEqualByComparingTo("987.65");
        assertThat(trade.figures().rMultiple()).isEqualByComparingTo("1"); // R stays from the prices
    }

    @Test
    void enter_exitsAddingUpToMoreThanTheSize_isInvalid() {
        assertThatThrownBy(() -> entered("1", exit(10, "2010", "0.6"), exit(20, "2010", "0.5")))
                .isInstanceOf(TradeExitsInvalidException.class);
    }

    @Test
    void enter_exitBeforeTheEntry_isInvalid() {
        assertThatThrownBy(() -> entered("1", exit(-1, "2010", "1"))).isInstanceOf(TradeExitsInvalidException.class);
    }

    @Test
    void enter_exitOfSizeZeroOrLess_isInvalid() {
        assertThatThrownBy(() -> entered("1", exit(1, "2010", "0"))).isInstanceOf(TradeExitsInvalidException.class);
        assertThatThrownBy(() -> entered("1", exit(1, "2010", "-1"))).isInstanceOf(TradeExitsInvalidException.class);
    }

    @Test
    void enter_moreThanFiftyExits_isRejected() {
        var exits = new ArrayList<ExitDraft>();
        for (var i = 0; i < Trade.MAX_EXITS + 1; i++) {
            exits.add(exit(i, "2010", "0.0001"));
        }

        assertThatThrownBy(() -> entered("1", exits.toArray(ExitDraft[]::new)))
                .isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void replaceExits_closedTradeLosingAnExit_isRefused() {
        var trade = entered("1", exit(10, "2010", "1"));

        assertThatThrownBy(() -> trade.replaceExits(List.of(exit(10, "2010", "0.5")), XAUUSD, NOW))
                .isInstanceOf(TradeTransitionException.class);
        assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
    }

    @Test
    void replaceExits_correctedClosedTrade_staysClosedWithNewFigures() {
        var trade = entered("1", exit(10, "2010", "1"));

        trade.replaceExits(List.of(exit(20, "2020", "1")), XAUUSD, NOW.plusSeconds(5));

        assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(trade.figures().grossResult()).isEqualByComparingTo("2000");
        assertThat(trade.closedAt()).isEqualTo(ENTRY.plusSeconds(1200));
        assertThat(trade.updatedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void replaceExits_openTradeCompleted_isClosed() {
        var trade = entered("1");

        trade.replaceExits(List.of(exit(10, "1990", "1")), XAUUSD, NOW);

        assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(trade.figures().rMultiple()).isEqualByComparingTo("-1");
    }

    @Test
    void replaceExits_plannedTrade_isRefused() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        assertThatThrownBy(() -> trade.replaceExits(List.of(), XAUUSD, NOW))
                .isInstanceOf(TradeTransitionException.class);
    }

    @Test
    void open_plannedTrade_isOpenWithItsEntry() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        trade.open(execution("2"), XAUUSD, PlanRequirement.NONE, NOW.plusSeconds(1));

        assertThat(trade.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(trade.execution().openedAt()).isEqualTo(ENTRY);
        assertThat(trade.figures().initialRisk()).isEqualByComparingTo("2000");
    }

    @Test
    void open_notPlanned_isRefused() {
        var trade = entered("1");

        assertThatThrownBy(() -> trade.open(execution("1"), XAUUSD, PlanRequirement.NONE, NOW))
                .isInstanceOf(TradeTransitionException.class);
    }

    @Test
    void open_planRequiredWithoutCompletePlan_isRefusedAndStaysPlanned() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        assertThatThrownBy(() -> trade.open(execution("2"), XAUUSD, new PlanRequirement(true, false), NOW))
                .isInstanceOf(TradePlanRequiredException.class);
        assertThat(trade.status()).isEqualTo(TradeStatus.PLANNED);

        trade.open(execution("2"), XAUUSD, new PlanRequirement(true, true), NOW);
        assertThat(trade.status()).isEqualTo(TradeStatus.OPEN);
    }

    @Test
    void open_settingOff_needsNoPlan() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        trade.open(execution("2"), XAUUSD, new PlanRequirement(false, false), NOW);

        assertThat(trade.status()).isEqualTo(TradeStatus.OPEN);
    }

    @Test
    void enter_planRequired_refusesAnOpenTradeButNotAClosedOne() {
        var required = new PlanRequirement(true, false);

        assertThatThrownBy(() -> Trade.enter(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        terms(),
                        execution("1"),
                        List.of(),
                        XAUUSD,
                        required,
                        NOW))
                .isInstanceOf(TradePlanRequiredException.class);
        var closed = Trade.enter(
                UUID.randomUUID(),
                UUID.randomUUID(),
                terms(),
                execution("1"),
                List.of(exit(1, "2010", "1")),
                XAUUSD,
                required,
                NOW);

        assertThat(closed.status()).isEqualTo(TradeStatus.CLOSED);
    }

    @Test
    void cancel_plannedTrade_isCancelledAndThenTakesNoOpenOrCancel() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        trade.cancel(NOW);

        assertThat(trade.status()).isEqualTo(TradeStatus.CANCELLED);
        assertThatThrownBy(() -> trade.cancel(NOW)).isInstanceOf(TradeTransitionException.class);
        assertThatThrownBy(() -> trade.open(execution("1"), XAUUSD, PlanRequirement.NONE, NOW))
                .isInstanceOf(TradeTransitionException.class);
    }

    @Test
    void cancel_closedTrade_isRefused() {
        var trade = entered("1", exit(1, "2010", "1"));

        assertThatThrownBy(() -> trade.cancel(NOW)).isInstanceOf(TradeTransitionException.class);
    }

    @Test
    void edit_closedTradeWithNewInstrumentValue_recomputesButKeepsTypedResults() {
        var typed = new ExitDraft(ENTRY.plusSeconds(60), d("2010.00"), d("1"), d("1.5"));
        var trade = Trade.enter(
                UUID.randomUUID(),
                UUID.randomUUID(),
                terms(),
                execution("2"),
                List.of(typed, exit(2, "2010.00", "1")),
                XAUUSD,
                NOW);
        var doubled = InstrumentSpec.of("XAUUSD", "100", "0.01", "2", 2, "USD");

        trade.edit(terms(), execution("2"), doubled, NOW);

        assertThat(trade.exits())
                .extracting(Exit::result)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(d("1.5"), d("2000"));
        assertThat(trade.figures().grossResult()).isEqualByComparingTo("2001.5");
    }

    @Test
    void edit_closedTradeWithSmallerSize_isInvalid() {
        var trade = entered("1", exit(1, "2010", "1"));

        assertThatThrownBy(() -> trade.edit(terms(), execution("0.5"), XAUUSD, NOW))
                .isInstanceOf(TradeExitsInvalidException.class);
    }

    @Test
    void edit_closedTradeWithLargerSize_wouldReopenAndIsRefused() {
        var trade = entered("1", exit(1, "2010", "1"));

        assertThatThrownBy(() -> trade.edit(terms(), execution("2"), XAUUSD, NOW))
                .isInstanceOf(TradeTransitionException.class);
    }

    @Test
    void edit_openTradeWithoutExecution_isRejected() {
        var trade = entered("1");

        assertThatThrownBy(() -> trade.edit(terms(), null, XAUUSD, NOW)).isInstanceOf(TradeRejectedException.class);
    }

    @Test
    void edit_plannedTradeWithExecution_isRejectedAndWithNewPlanIsKept() {
        var trade = Trade.plan(UUID.randomUUID(), UUID.randomUUID(), terms(plan()), NOW);

        assertThatThrownBy(() -> trade.edit(terms(plan()), execution("1"), XAUUSD, NOW))
                .isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> trade.edit(terms(), null, XAUUSD, NOW)).isInstanceOf(TradeRejectedException.class);

        var next = new PlannedLevels(d("1999"), d("1980"), null, d("1"));
        trade.edit(terms(next), null, XAUUSD, NOW.plusSeconds(3));

        assertThat(trade.terms().planned()).isEqualTo(next);
        assertThat(trade.updatedAt()).isEqualTo(NOW.plusSeconds(3));
    }

    @Test
    void stored_raisesTheVersion() {
        var trade = entered("1");

        trade.stored();

        assertThat(trade.version()).isEqualTo(1);
    }

    @Test
    void parts_withoutTheirRequiredFields_areRejected() {
        assertThatThrownBy(() -> new Execution(null, d("1"), d("1"), null, null, null, null))
                .isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> new ExitDraft(ENTRY, null, d("1"), null)).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() ->
                        new TradeTerms(null, UUID.randomUUID(), null, Direction.LONG, null, null, null, null, null))
                .isInstanceOf(TradeRejectedException.class);
        var defaults = new TradeTerms(
                UUID.randomUUID(), UUID.randomUUID(), null, Direction.SHORT, null, null, null, null, null);
        assertThat(defaults.planned()).isEqualTo(PlannedLevels.NONE);
        assertThat(defaults.commission()).isZero();
        assertThat(defaults.tags()).isEmpty();
    }

    @Test
    void direction_ofApiValue_isParsedOrRejected() {
        assertThat(Direction.of("SHORT")).isEqualTo(Direction.SHORT);
        assertThatThrownBy(() -> Direction.of("short")).isInstanceOf(TradeRejectedException.class);
        assertThatThrownBy(() -> Direction.of(null)).isInstanceOf(TradeRejectedException.class);
    }
}
