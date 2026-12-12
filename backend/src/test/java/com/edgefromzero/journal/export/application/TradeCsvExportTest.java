package com.edgefromzero.journal.export.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.journal.export.application.TradeCsvRow.ChecklistPart;
import com.edgefromzero.journal.export.application.TradeCsvRow.ExitPart;
import com.edgefromzero.journal.export.application.TradeCsvRow.MistakePart;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class TradeCsvExportTest {

    private static final UUID MEMBER = UUID.fromString("0193b5a0-0000-7000-8000-00000000aaaa");
    private static final ZoneId HANOI = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T20:00:00Z"), ZoneOffset.UTC);

    /** A store answering a fixed count and rows, in batches of the requested size. */
    private static final class FakeStore implements TradeCsvStore {
        private final long count;
        private final List<TradeCsvRow> rows;
        private final List<Integer> batchSizes = new ArrayList<>();
        private boolean streamed;

        FakeStore(long count, List<TradeCsvRow> rows) {
            this.count = count;
            this.rows = rows;
        }

        @Override
        public long count(UUID userId, TradeFilter filter) {
            return count;
        }

        @Override
        public void stream(UUID userId, TradeFilter filter, int batchSize, Consumer<List<TradeCsvRow>> batch) {
            streamed = true;
            for (var i = 0; i < rows.size(); i += batchSize) {
                var part = rows.subList(i, Math.min(rows.size(), i + batchSize));
                batchSizes.add(part.size());
                batch.accept(part);
            }
        }
    }

    private static TradeCsvRow full() {
        return new TradeCsvRow(
                UUID.fromString("0193b5a0-0000-7000-8000-000000000001"),
                "Main, live",
                "USD",
                "XAUUSD",
                "LONG",
                "CLOSED",
                "H1",
                "Breakout",
                new BigDecimal("2000.00000000"),
                new BigDecimal("1990.00000000"),
                new BigDecimal("2020.00000000"),
                new BigDecimal("1.0000"),
                Instant.parse("2026-12-01T08:00:00Z"),
                new BigDecimal("2000.50000000"),
                new BigDecimal("1.0000"),
                new BigDecimal("1990"),
                null,
                new BigDecimal("1995"),
                null,
                List.of(
                        new ExitPart(
                                Instant.parse("2026-12-01T09:00:00Z"), new BigDecimal("2010"), new BigDecimal("0.5")),
                        new ExitPart(
                                Instant.parse("2026-12-01T10:30:00Z"), new BigDecimal("2015"), new BigDecimal("0.5"))),
                Instant.parse("2026-12-01T10:30:00Z"),
                new BigDecimal("-7.0000"),
                new BigDecimal("0.0000"),
                new BigDecimal("1250.0000"),
                new BigDecimal("1243.0000"),
                new BigDecimal("1050.0000"),
                new BigDecimal("1.1838"),
                "IMPORT",
                "12345",
                List.of("gold", "london"),
                List.of("Max trades a day"),
                "=SUM(A1)",
                List.of("Trend", "Level"),
                "Uptrend on D1",
                "Line one\nline two",
                "Close under 1990",
                4,
                List.of("CALM"),
                2,
                List.of(new ChecklistPart("Trend agrees", "YES"), new ChecklistPart("News, checked", "NA")),
                "PARTLY",
                List.of(new MistakePart("Moved stop", new BigDecimal("0.5000")), new MistakePart("FOMO", null)),
                List.of("CALM", "FRUSTRATED"),
                3,
                "Waited \"patiently\"",
                "@risk",
                UUID.fromString("0193b5a0-0000-7000-8000-000000000099"),
                3);
    }

    private static TradeCsvRow planned(int n) {
        return new TradeCsvRow(
                UUID.fromString("0193b5a0-0000-7000-8000-" + String.format("%012d", n)),
                "Main",
                "USD",
                "EURUSD",
                "SHORT",
                "PLANNED",
                null,
                null,
                new BigDecimal("1.1"),
                new BigDecimal("1.2"),
                null,
                new BigDecimal("1"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null,
                "MANUAL",
                null,
                List.of(),
                List.of(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                List.of(),
                null,
                null,
                null,
                null,
                0);
    }

    private static String run(TradeCsvExport export, List<String> fileNames) {
        var out = new ByteArrayOutputStream();
        export.exportMyTrades(MEMBER, TradeFilter.ALL, fileName -> {
            fileNames.add(fileName);
            return out;
        });
        return out.toString(StandardCharsets.UTF_8);
    }

    private static TradeCsvExport export(FakeStore store) {
        return new TradeCsvExport(store, ids -> Map.of(MEMBER, HANOI), CLOCK);
    }

    @Test
    void exportMyTrades_fullTrade_writesEveryFieldGuardedAndQuoted() {
        var fileNames = new ArrayList<String>();

        var csv = run(export(new FakeStore(1, List.of(full()))), fileNames);

        assertThat(fileNames).containsExactly("journal-trades-2026-12-12.csv");
        assertThat(csv).startsWith("﻿id,account,account_currency,instrument,direction,status,");
        var lines = csv.substring(1).split("\r\n", -1);
        assertThat(lines[0].split(",")).hasSize(TradeCsvColumns.HEADER.size());
        assertThat(lines[1])
                .startsWith("0193b5a0-0000-7000-8000-000000000001,\"Main, live\",USD,XAUUSD,LONG,CLOSED,H1,Breakout,"
                        + "2000,1990,2020,1,2026-12-01T15:00:00+07:00,2000.5,1,1990,,1995,,"
                        + "2026-12-01T16:00:00+07:00@2010×0.5; 2026-12-01T17:30:00+07:00@2015×0.5,"
                        + "2026-12-01T17:30:00+07:00,'-7,0,1250,1243,1050,1.1838,9000,IMPORT,12345,gold; london,"
                        + "Max trades a day,'=SUM(A1),Trend; Level,Uptrend on D1,\"Line one\nline two\","
                        + "Close under 1990,4,CALM,2,\"Trend agrees=YES; News, checked=NA\",PARTLY,"
                        + "Moved stop (0.5 R); FOMO,CALM; FRUSTRATED,3,\"Waited \"\"patiently\"\"\",'@risk,"
                        + "0193b5a0-0000-7000-8000-000000000099,3");
        assertThat(lines[2]).isEmpty();
    }

    @Test
    void exportMyTrades_plannedTrade_leavesMissingPartsEmpty() {
        var csv = run(export(new FakeStore(1, List.of(planned(1)))), new ArrayList<>());

        var line = csv.split("\r\n")[1];
        assertThat(line)
                .isEqualTo("0193b5a0-0000-7000-8000-000000000001,Main,USD,EURUSD,SHORT,PLANNED,,,1.1,1.2,,1,,,,,,,,,,"
                        + "0,0,,,,,,MANUAL,,,,,,,,,,,,,,,,,,,,0");
    }

    @Test
    void exportMyTrades_manyTrades_streamsInBatchesOf500() {
        var rows = new ArrayList<TradeCsvRow>();
        for (var i = 0; i < 1001; i++) {
            rows.add(planned(i));
        }
        var store = new FakeStore(rows.size(), rows);

        var csv = run(export(store), new ArrayList<>());

        assertThat(store.batchSizes).containsExactly(500, 500, 1);
        assertThat(csv.split("\r\n")).hasSize(1002);
    }

    @Test
    void exportMyTrades_moreThanMaxRows_isRefusedBeforeAnythingIsOpened() {
        var store = new FakeStore(TradeCsvExport.MAX_ROWS + 1, List.of());
        var fileNames = new ArrayList<String>();

        assertThatThrownBy(() -> run(export(store), fileNames))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(TradeExportErrorCode.EXPORT_TOO_LARGE));
        assertThat(fileNames).isEmpty();
        assertThat(store.streamed).isFalse();
    }

    @Test
    void exportMyTrades_exactlyMaxRows_isAllowed() {
        var store = new FakeStore(TradeCsvExport.MAX_ROWS, List.of());

        var csv = run(export(store), new ArrayList<>());

        assertThat(csv.split("\r\n")).hasSize(1);
        assertThat(store.streamed).isTrue();
    }

    @Test
    void exportMyTrades_memberWithoutZone_writesUtc() {
        var export = new TradeCsvExport(new FakeStore(1, List.of(full())), ids -> Map.of(), CLOCK);
        var fileNames = new ArrayList<String>();

        var csv = run(export, fileNames);

        assertThat(fileNames).containsExactly("journal-trades-2026-12-11.csv");
        assertThat(csv).contains(",2026-12-01T08:00:00Z,");
    }
}
