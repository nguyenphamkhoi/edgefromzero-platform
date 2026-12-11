package com.edgefromzero.journal.trade.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-03's two aggregate methods: a Trade created from a report position and the same position imported again. */
class TradeImportTest {

    private static final InstrumentSpec XAU = InstrumentSpec.of("XAUUSD", "100", "0.01", "1", 2, "USD");
    private static final Instant OPEN = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant CLOSE = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");

    private static TradeTerms terms() {
        return new TradeTerms(
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                Direction.LONG,
                null,
                null,
                new BigDecimal("-0.70"),
                BigDecimal.ZERO,
                List.of());
    }

    private static Execution execution(String entry, String size, String sl, String tp) {
        return new Execution(
                OPEN,
                new BigDecimal(entry),
                new BigDecimal(size),
                null,
                null,
                sl == null ? null : new BigDecimal(sl),
                tp == null ? null : new BigDecimal(tp));
    }

    private static Trade imported() {
        return Trade.imported(
                UUID.randomUUID(),
                UUID.randomUUID(),
                terms(),
                execution("2000.00", "0.10", "1990.00", "2030.00"),
                new ExitDraft(CLOSE, new BigDecimal("2010.00"), new BigDecimal("0.10"), new BigDecimal("100.00")),
                UUID.randomUUID(),
                "1001",
                XAU,
                NOW);
    }

    @Test
    void imported_isAClosedImportWithTheReportsProfitAndNoInitialStop() {
        var trade = imported();

        assertThat(trade.source()).isEqualTo(TradeSource.IMPORT);
        assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(trade.externalPositionId()).isEqualTo("1001");
        assertThat(trade.importBatchId()).isNotNull();
        assertThat(trade.closedAt()).isEqualTo(CLOSE);
        assertThat(trade.exits()).singleElement().satisfies(exit -> {
            assertThat(exit.result()).isEqualByComparingTo("100.00");
            assertThat(exit.resultEntered()).isTrue();
        });
        assertThat(trade.execution().initialSl()).isNull();
        assertThat(trade.execution().finalSl()).isEqualByComparingTo("1990.00");
        assertThat(trade.figures().grossResult()).isEqualByComparingTo("100.00");
        assertThat(trade.figures().netResult()).isEqualByComparingTo("99.30");
        assertThat(trade.figures().rMultiple()).isNull();
    }

    @Test
    void imported_closeBeforeOpen_isRefused() {
        assertThatThrownBy(() -> Trade.imported(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        terms(),
                        execution("2000.00", "0.10", null, null),
                        new ExitDraft(
                                OPEN.minusSeconds(60), new BigDecimal("2010"), new BigDecimal("0.10"), BigDecimal.ONE),
                        UUID.randomUUID(),
                        "1",
                        XAU,
                        NOW))
                .isInstanceOf(TradeExitsInvalidException.class);
    }

    @Test
    void reimport_changesTheExecutionOnly_keepsTheInitialStopAndTheTerms() {
        var stored = imported();
        var withStop = new Trade(
                stored.id(),
                stored.userId(),
                stored.source(),
                stored.importBatchId(),
                stored.externalPositionId(),
                List.of(),
                stored.status(),
                new TradeTerms(
                        stored.terms().accountId(),
                        stored.terms().instrumentId(),
                        UUID.randomUUID(),
                        Direction.LONG,
                        null,
                        null,
                        stored.terms().commission(),
                        stored.terms().swap(),
                        List.of("news")),
                new Execution(
                        OPEN,
                        new BigDecimal("2000.00"),
                        new BigDecimal("0.10"),
                        new BigDecimal("1995.00"),
                        new BigDecimal("2020.00"),
                        null,
                        null),
                stored.exits(),
                stored.closedAt(),
                stored.figures(),
                stored.createdAt(),
                stored.updatedAt(),
                3);

        withStop.reimport(
                execution("2001.00", "0.10", "1999.00", null),
                new ExitDraft(CLOSE, new BigDecimal("2011.00"), new BigDecimal("0.10"), new BigDecimal("100.00")),
                new BigDecimal("-1.00"),
                new BigDecimal("-0.50"),
                XAU,
                NOW);

        assertThat(withStop.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(withStop.execution().entryPrice()).isEqualByComparingTo("2001.00");
        assertThat(withStop.execution().initialSl()).isEqualByComparingTo("1995.00");
        assertThat(withStop.execution().initialTp()).isEqualByComparingTo("2020.00");
        assertThat(withStop.execution().finalSl()).isEqualByComparingTo("1999.00");
        assertThat(withStop.terms().setupId()).isNotNull();
        assertThat(withStop.terms().tags()).containsExactly("news");
        assertThat(withStop.terms().commission()).isEqualByComparingTo("-1.00");
        assertThat(withStop.figures().netResult()).isEqualByComparingTo("98.50");
        assertThat(withStop.figures().rMultiple()).isEqualByComparingTo("1.6667");
        assertThat(withStop.version()).isEqualTo(3);
    }

    @Test
    void reimport_ofAPlannedTrade_isRefused() {
        var planned = Trade.plan(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new TradeTerms(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null,
                        Direction.LONG,
                        null,
                        new PlannedLevels(new BigDecimal("2000"), new BigDecimal("1990"), null, new BigDecimal("1")),
                        null,
                        null,
                        List.of()),
                NOW);

        assertThatThrownBy(() -> planned.reimport(
                        execution("2000", "1", null, null),
                        new ExitDraft(CLOSE, new BigDecimal("2001"), BigDecimal.ONE, BigDecimal.ONE),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        XAU,
                        NOW))
                .isInstanceOf(TradeTransitionException.class);
    }
}
