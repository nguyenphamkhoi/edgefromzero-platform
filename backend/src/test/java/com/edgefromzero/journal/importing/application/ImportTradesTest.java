package com.edgefromzero.journal.importing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.account.FakeTradingAccountStore;
import com.edgefromzero.journal.account.application.AccountErrorCode;
import com.edgefromzero.journal.account.domain.AccountDetails;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.importing.FakeImportBatchStore;
import com.edgefromzero.journal.importing.domain.ImportFormat;
import com.edgefromzero.journal.importing.domain.LoginHash;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import com.edgefromzero.journal.trade.FakeTradeStore;
import com.edgefromzero.journal.trade.application.TradeDeletionHook;
import com.edgefromzero.journal.trade.application.TradeEntered;
import com.edgefromzero.journal.trade.application.TradeEntryHook;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** The application rules of JRN-03 with in-memory stores: dry run, import, duplicates, login, undo, the hooks. */
class ImportTradesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");
    private static final String HEADER =
            "Time;Position;Symbol;Type;Volume;Price;S / L;T / P;Time;Price;Commission;Swap;Profit\n";

    private final FakeImportBatchStore batches = new FakeImportBatchStore();
    private final FakeTradingAccountStore accounts = new FakeTradingAccountStore();
    private final FakeInstrumentStore instruments = new FakeInstrumentStore();
    private final FakeTradeStore trades = new FakeTradeStore();
    private final List<TradeEntered> entered = new ArrayList<>();
    private final UUID ada = UUID.randomUUID();
    private final Set<UUID> noted = new HashSet<>();
    /** The position ids of the Trades each deletion hook call got, read while they still existed. */
    private final List<List<String>> deleting = new ArrayList<>();

    private ImportTrades service;
    private UUID account;

    @BeforeEach
    void setUp() {
        var factory = new DefaultListableBeanFactory();
        factory.registerSingleton("recordingHook", (TradeEntryHook) entered::add);
        factory.registerSingleton("notes", (TradesWithNotes) (user, ids) -> Set.copyOf(noted));
        factory.registerSingleton("deletionHook", (TradeDeletionHook)
                (user, ids) -> deleting.add(trades.findAllOf(user).stream()
                        .filter(trade -> ids.contains(trade.id()))
                        .map(trade -> trade.externalPositionId())
                        .toList()));
        service = new ImportTrades(
                batches,
                accounts,
                instruments,
                trades,
                factory.getBeanProvider(TradeEntryHook.class),
                factory.getBeanProvider(TradeDeletionHook.class),
                factory.getBeanProvider(TradesWithNotes.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
        account = account(false, 120);
        instruments.put(Instrument.create(
                UUID.randomUUID(), ada, InstrumentSpec.of("XAUUSD", "100", "0.01", "1", 2, "USD"), NOW));
    }

    private UUID account(boolean archived, int offset) {
        var created = TradingAccount.create(
                UUID.randomUUID(), ada, AccountDetails.of("Main", null, "MT5", "DEMO", "USD", offset, "100"), NOW);
        if (archived) {
            created.change(created.details(), true, NOW);
        }
        accounts.put(created);
        return created.id();
    }

    private static byte[] csv(String... rows) {
        return (HEADER + String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static String row(String position, String open, String close, String profit) {
        return open + ";" + position + ";XAUUSD;buy;0.10;2000.00;0;;" + close + ";2010.00;-0.70;0;" + profit;
    }

    private static byte[] html(String login) {
        return ("<html><table><tr><td>Account:</td><td>" + login + " (USD, Demo)</td></tr>"
                        + "<tr><th>Positions</th></tr><tr><td>Time</td><td>Position</td><td>Symbol</td><td>Type</td>"
                        + "<td>Volume</td><td>Price</td><td>S / L</td><td>T / P</td><td>Time</td><td>Price</td>"
                        + "<td>Commission</td><td>Swap</td><td>Profit</td></tr><tr><td>2026.12.01 10:00</td><td>77</td>"
                        + "<td>XAUUSD</td><td>sell</td><td>1</td><td>2000</td><td></td><td></td>"
                        + "<td>2026.12.01 11:00</td><td>1990</td><td>0</td><td>0</td><td>1 000.00</td></tr>"
                        + "</table></html>")
                .getBytes(StandardCharsets.UTF_8);
    }

    private ImportViews.ImportResult run(byte[] content, boolean dryRun) {
        return service.importTradeReport(ada, account, "report.csv", content, dryRun, false);
    }

    private static ErrorCode code(Runnable call) {
        try {
            call.run();
        } catch (BusinessException e) {
            return e.errorCode();
        }
        throw new AssertionError("no business error");
    }

    @Test
    void dryRun_readsEveryRow_writesNothing() {
        var result = run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), true);

        assertThat(result.batch()).isNull();
        assertThat(result.format()).isEqualTo(ImportFormat.CSV);
        assertThat(result.serverUtcOffsetMinutes()).isEqualTo(120);
        assertThat(result.counts()).isEqualTo(new ImportViews.ImportCounts(1, 0, 0));
        assertThat(result.rows()).singleElement().satisfies(view -> {
            assertThat(view.outcome()).isEqualTo(RowOutcome.CREATE);
            assertThat(view.openedAt()).isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
            assertThat(view.volume()).isEqualTo("0.1");
        });
        assertThat(trades.findAllOf(ada)).isEmpty();
        assertThat(batches.allOf(ada)).isEmpty();
        assertThat(entered).isEmpty();
        assertThat(batches.locks).isZero();
    }

    @Test
    void import_createsClosedImportedTradesAndTheBatch_handsThemToTheHooksInEntryOrder() {
        var result = run(
                csv(
                        row("2", "2026.12.02 10:00", "2026.12.02 11:00", "100"),
                        row("1", "2026.12.01 10:00", "2026.12.01 11:00", "50")),
                false);

        assertThat(result.batch()).isNotNull();
        assertThat(result.batch().createdCount()).isEqualTo(2);
        var stored = trades.findAllOf(ada);
        assertThat(stored).hasSize(2).allSatisfy(trade -> {
            assertThat(trade.source()).isEqualTo(TradeSource.IMPORT);
            assertThat(trade.status()).isEqualTo(TradeStatus.CLOSED);
            assertThat(trade.importBatchId()).isEqualTo(result.batch().id());
        });
        assertThat(entered)
                .extracting(TradeEntered::openedAt)
                .containsExactly(Instant.parse("2026-12-01T08:00:00Z"), Instant.parse("2026-12-02T08:00:00Z"));
        assertThat(batches.locks).isEqualTo(1);
    }

    @Test
    void import_samePositionAgain_updatesTheExecutionOnly() {
        run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), false);
        var first = trades.findAllOf(ada).get(0);

        var again = run(csv(row("1", "2026.12.01 10:05", "2026.12.01 11:00", "120")), false);

        assertThat(again.counts()).isEqualTo(new ImportViews.ImportCounts(0, 1, 0));
        var updated = trades.findAllOf(ada);
        assertThat(updated).singleElement().satisfies(trade -> {
            assertThat(trade.id()).isEqualTo(first.id());
            assertThat(trade.execution().openedAt()).isEqualTo(Instant.parse("2026-12-01T08:05:00Z"));
            assertThat(trade.figures().grossResult()).isEqualByComparingTo("120");
            assertThat(trade.importBatchId()).isNotEqualTo(again.batch().id());
        });
        assertThat(entered).hasSize(1);
    }

    @Test
    void import_refusedRows_doNotStopTheOthers() {
        var result = run(
                csv(
                        row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100"),
                        row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100"),
                        "2026.12.01 10:00;2;XAUUSD;buy;0.10;2000.00;0;;;;-0.70;0;",
                        row("3", "bad", "2026.12.01 11:00", "1"),
                        "2026.12.01 10:00;4;GER40;buy;1;1;;;2026.12.01 11:00;2;0;0;1",
                        "2026.12.01 10:00;5;XAUUSD;buy stop;1;1;;;2026.12.01 11:00;2;0;0;1",
                        "2026.12.01 10:00;6;XAUUSD;buy;1;1.234;;;2026.12.01 11:00;2;0;0;1",
                        "2026.12.01 10:00;7;XAUUSD;buy;1;1;;;2026.12.01 09:00;2;0;0;1",
                        "2026.12.01 10:00;8;XAUUSD;buy;1;1;;;2026.12.01 11:00;2;0;0;",
                        "2026.12.01 10:00;;XAUUSD;buy;1;1;;;2026.12.01 11:00;2;0;0;1"),
                false);

        assertThat(result.counts()).isEqualTo(new ImportViews.ImportCounts(1, 0, 9));
        assertThat(result.rows())
                .extracting(ImportViews.ImportRowView::reason)
                .containsExactly(
                        null,
                        "This position appears more than once in the report.",
                        "The position is not closed; only closed positions are imported.",
                        "Time \"bad\" is not a time like 2026.12.01 10:00:00.",
                        "Unknown instrument \"GER40\"; add it on the Instruments page and import again.",
                        "Type \"buy stop\" is not buy or sell; only buy and sell positions are imported.",
                        "Price may have at most 2 decimals for this instrument.",
                        "An exit cannot be before the entry.",
                        "Profit is empty.",
                        "The row has no position id.");
        assertThat(batches.allOf(ada))
                .singleElement()
                .satisfies(batch -> assertThat(batch.report())
                        .extracting(line -> line.outcome())
                        .containsExactly(
                                RowOutcome.CREATE,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED,
                                RowOutcome.REFUSED));
    }

    @Test
    void import_firstReportWithALogin_storesItsHash_aLaterOtherLoginIsAMismatch() {
        var dry = service.importTradeReport(ada, account, "r.html", html("51234567"), true, false);
        assertThat(dry.loginMatches()).isNull();
        assertThat(batches.hashOf(account)).isNull();

        service.importTradeReport(ada, account, "r.html", html("51234567"), false, false);
        assertThat(batches.hashOf(account)).isEqualTo(LoginHash.of("51234567"));

        assertThat(service.importTradeReport(ada, account, "r.html", html("51234567"), true, false)
                        .loginMatches())
                .isTrue();
        assertThat(service.importTradeReport(ada, account, "r.html", html("99999999"), true, false)
                        .loginMatches())
                .isFalse();
        assertThat(code(() -> service.importTradeReport(ada, account, "r.html", html("99999999"), false, false)))
                .isEqualTo(ImportErrorCode.IMPORT_ACCOUNT_MISMATCH);

        var confirmed = service.importTradeReport(ada, account, "r.html", html("99999999"), false, true);

        assertThat(confirmed.batch()).isNotNull();
        assertThat(confirmed.counts().updated()).isEqualTo(1);
        assertThat(batches.hashOf(account)).isEqualTo(LoginHash.of("51234567"));
    }

    @Test
    void import_reportWithoutLogin_passes() {
        batches.putHash(account, LoginHash.of("1"));

        var result = run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), false);

        assertThat(result.loginMatches()).isNull();
        assertThat(result.batch()).isNotNull();
    }

    @Test
    void import_accountRules_areNotFoundArchivedAndFileRefusals() {
        var archived = account(true, 0);
        var bobs = TradingAccount.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AccountDetails.of("Bob", null, "MT5", "DEMO", "USD", 0, "1"),
                NOW);
        accounts.put(bobs);
        var file = csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "1"));

        assertThat(code(() -> service.importTradeReport(ada, bobs.id(), "f", file, true, false)))
                .isEqualTo(AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND);
        assertThat(code(() -> service.importTradeReport(ada, archived, "f", file, true, false)))
                .isEqualTo(TradeErrorCode.ACCOUNT_ARCHIVED);
        assertThat(code(() -> run(new byte[0], true))).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(code(() -> run(new byte[5 * 1024 * 1024 + 1], true)))
                .isEqualTo(ImportErrorCode.IMPORT_FILE_TOO_LARGE);
        assertThat(code(() -> run("plain words".getBytes(StandardCharsets.UTF_8), true)))
                .isEqualTo(ImportErrorCode.IMPORT_FORMAT_UNKNOWN);
        assertThat(code(() -> run("Time;Position\n1;2\n".getBytes(StandardCharsets.UTF_8), true)))
                .isEqualTo(ImportErrorCode.IMPORT_LAYOUT_UNKNOWN);
        var many = new StringBuilder(HEADER);
        for (var i = 0; i <= 5_000; i++) {
            many.append(row(Integer.toString(i), "2026.12.01 10:00", "2026.12.01 11:00", "1"))
                    .append('\n');
        }
        assertThat(code(() -> run(many.toString().getBytes(StandardCharsets.UTF_8), true)))
                .isEqualTo(ImportErrorCode.IMPORT_FILE_TOO_LARGE);
    }

    @Test
    void undo_deletesTheCreatedTradesOnly_onceOnly() {
        var first = run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), false);
        var second = run(
                csv(
                        row("1", "2026.12.01 10:00", "2026.12.01 11:00", "110"),
                        row("2", "2026.12.02 10:00", "2026.12.02 11:00", "100")),
                false);

        var undone = service.undoImport(ada, second.batch().id());

        assertThat(undone.deletedTrades()).isEqualTo(1);
        // the hooks got the created Trade's id before it was deleted; the updated one is not passed
        assertThat(deleting).containsExactly(List.of("2"));
        assertThat(trades.findAllOf(ada)).singleElement().satisfies(trade -> {
            assertThat(trade.externalPositionId()).isEqualTo("1");
            assertThat(trade.figures().grossResult()).isEqualByComparingTo("110");
        });
        assertThat(service.getMyImport(ada, second.batch().id()).batch().undoneAt())
                .isEqualTo(NOW);
        assertThat(code(() -> service.undoImport(ada, second.batch().id())))
                .isEqualTo(ImportErrorCode.IMPORT_ALREADY_UNDONE);
        assertThat(deleting).hasSize(1);
        assertThat(code(() ->
                        service.undoImport(UUID.randomUUID(), first.batch().id())))
                .isEqualTo(ImportErrorCode.IMPORT_NOT_FOUND);
    }

    @Test
    void getMyImport_countsTheCreatedTradesWithNotes() {
        var result = run(
                csv(
                        row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100"),
                        row("2", "2026.12.02 10:00", "2026.12.02 11:00", "100")),
                false);
        noted.add(trades.findAllOf(ada).get(0).id());
        noted.add(UUID.randomUUID()); // not one of the batch's

        var detail = service.getMyImport(ada, result.batch().id());

        assertThat(detail.createdTradesWithNotes()).isEqualTo(1);
        assertThat(detail.rows())
                .extracting(ImportViews.ImportReportRowView::positionId)
                .containsExactly("1", "2");
        assertThat(code(() ->
                        service.getMyImport(UUID.randomUUID(), result.batch().id())))
                .isEqualTo(ImportErrorCode.IMPORT_NOT_FOUND);
    }

    @Test
    void listMyImports_pagesTheCallersBatches_checksTheLimits() {
        run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), false);

        var page = service.listMyImports(ada, null, 0, 20);

        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items())
                .singleElement()
                .satisfies(view -> assertThat(view.fileName()).isEqualTo("report.csv"));
        assertThat(service.listMyImports(ada, UUID.randomUUID(), 0, 20).total()).isZero();
        assertThat(code(() -> service.listMyImports(ada, null, 0, 101))).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(code(() -> service.listMyImports(ada, null, -1, 10))).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void import_updateThatLostToAnEdit_isRefused() {
        run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "100")), false);
        var stored = trades.findAllOf(ada).get(0);
        trades.update(stored, 0, "owner"); // the owner's edit raises the stored version

        var again = run(csv(row("1", "2026.12.01 10:00", "2026.12.01 11:00", "120")), false);

        assertThat(again.rows()).singleElement().satisfies(view -> {
            assertThat(view.outcome()).isEqualTo(RowOutcome.REFUSED);
            assertThat(view.reason()).contains("changed while importing");
        });
        assertThat(again.batch().refusedCount()).isEqualTo(1);
    }

    @Test
    void import_htmlReport_readsThousandsSeparatorsAndSells() {
        var result = service.importTradeReport(ada, account, "r.html", html("1"), false, false);

        assertThat(result.format()).isEqualTo(ImportFormat.MT5_HTML);
        assertThat(trades.findAllOf(ada)).singleElement().satisfies(trade -> {
            assertThat(trade.terms().direction().name()).isEqualTo("SHORT");
            assertThat(trade.figures().grossResult()).isEqualByComparingTo("1000");
        });
    }
}
