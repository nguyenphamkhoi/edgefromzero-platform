package com.edgefromzero.journal.importing.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.account.application.AccountErrorCode;
import com.edgefromzero.journal.account.application.TradingAccountStore;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.importing.application.ImportViews.ImportBatchPage;
import com.edgefromzero.journal.importing.application.ImportViews.ImportCounts;
import com.edgefromzero.journal.importing.application.ImportViews.ImportDetail;
import com.edgefromzero.journal.importing.application.ImportViews.ImportReportRowView;
import com.edgefromzero.journal.importing.application.ImportViews.ImportResult;
import com.edgefromzero.journal.importing.application.ImportViews.ImportRowView;
import com.edgefromzero.journal.importing.application.ImportViews.UndoResult;
import com.edgefromzero.journal.importing.domain.ImportAlreadyUndoneException;
import com.edgefromzero.journal.importing.domain.ImportBatch;
import com.edgefromzero.journal.importing.domain.LoginHash;
import com.edgefromzero.journal.importing.domain.ParsedReport;
import com.edgefromzero.journal.importing.domain.ReportLine;
import com.edgefromzero.journal.importing.domain.ReportReader;
import com.edgefromzero.journal.importing.domain.ReportRejectedException;
import com.edgefromzero.journal.importing.domain.ReportRow;
import com.edgefromzero.journal.importing.domain.ReportValues;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import com.edgefromzero.journal.importing.domain.RowRefusedException;
import com.edgefromzero.journal.instrument.application.InstrumentStore;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.money.domain.Decimals;
import com.edgefromzero.journal.trade.application.TradeDeletionHook;
import com.edgefromzero.journal.trade.application.TradeEntered;
import com.edgefromzero.journal.trade.application.TradeEntryHook;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.application.TradeStore;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.Execution;
import com.edgefromzero.journal.trade.domain.ExitDraft;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeExitsInvalidException;
import com.edgefromzero.journal.trade.domain.TradeNumbers;
import com.edgefromzero.journal.trade.domain.TradeRejectedException;
import com.edgefromzero.journal.trade.domain.TradeTerms;
import com.edgefromzero.journal.trade.domain.TradeTransitionException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-03: a Member imports the closed positions of an MT5 history report (HTML) or a CSV into one of their Trading
 * accounts (ADR 0024, decisions 13–15), {@code JOURNAL_USE}. A dry run reads the file and answers every row's outcome
 * without writing anything; the import writes the batch, its report and the Trades in one transaction, and a refused row
 * does not stop the others. A position already imported into the account (same position id) is updated in its execution
 * fields only. The report's login is compared by its SHA-256 with the one stored for the account; the number is never
 * stored, logged or returned. Every method reads or writes only the caller's rows: another member's account or batch
 * answers {@code 404}, whatever the caller's roles. The uploaded file is not stored. Not audited, no event (JRN-13's rule
 * check runs through {@link TradeEntryHook} for each created Trade, in entry order).
 */
@Service
public class ImportTrades {

    public static final int MAX_SIZE = 100;
    private static final int INSTRUMENT_PAGE = 100;

    private final ImportBatchStore batches;
    private final TradingAccountStore accounts;
    private final InstrumentStore instruments;
    private final TradeStore trades;
    private final ObjectProvider<TradeEntryHook> entryHooks;
    private final ObjectProvider<TradeDeletionHook> deletionHooks;
    private final ObjectProvider<TradesWithNotes> notes;
    private final Clock clock;

    public ImportTrades(
            ImportBatchStore batches,
            TradingAccountStore accounts,
            InstrumentStore instruments,
            TradeStore trades,
            ObjectProvider<TradeEntryHook> entryHooks,
            ObjectProvider<TradeDeletionHook> deletionHooks,
            ObjectProvider<TradesWithNotes> notes,
            Clock clock) {
        this.batches = batches;
        this.accounts = accounts;
        this.instruments = instruments;
        this.trades = trades;
        this.entryHooks = entryHooks;
        this.deletionHooks = deletionHooks;
        this.notes = notes;
        this.clock = clock;
    }

    /**
     * Reads {@code content} and answers each row's outcome; with {@code dryRun} nothing is written, else the batch and
     * its Trades are. A report of another login than the account's is {@code 409 IMPORT_ACCOUNT_MISMATCH} unless
     * {@code confirmAccount} (the stored hash stays).
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public ImportResult importTradeReport(
            UUID member,
            UUID accountId,
            @Nullable String fileName,
            byte[] content,
            boolean dryRun,
            boolean confirmAccount) {
        if (content.length > ReportReader.MAX_BYTES) {
            throw new BusinessException(
                    ImportErrorCode.IMPORT_FILE_TOO_LARGE, "The file is larger than 5 MB; import it in parts.");
        }
        if (content.length == 0) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "file is empty.");
        }
        var account = account(member, accountId);
        if (account.archived()) {
            throw new BusinessException(
                    TradeErrorCode.ACCOUNT_ARCHIVED, "This account is archived; unarchive it to import trades.");
        }
        var report = read(content);
        var name = ImportBatch.fileName(fileName);
        var storedHash = dryRun ? batches.loginHash(member, accountId) : batches.lockLoginHash(member, accountId);
        var reportHash = report.login() == null ? null : LoginHash.of(report.login());
        var loginMatches = storedHash == null || reportHash == null ? null : storedHash.equals(reportHash);
        if (!dryRun && Boolean.FALSE.equals(loginMatches) && !confirmAccount) {
            throw new BusinessException(
                    ImportErrorCode.IMPORT_ACCOUNT_MISMATCH,
                    "This report is of another login than the one imported into this account before; confirm to"
                            + " import it anyway.");
        }
        var now = clock.instant();
        var batchId = dryRun ? null : Ids.newId();
        var rows = plan(member, account, report, batchId, now);
        if (!dryRun) {
            write(member, account, report, name, batchId, rows, now);
            if (storedHash == null && reportHash != null) {
                batches.storeLoginHash(member, accountId, reportHash);
            }
        }
        var views = rows.stream().map(Planned::view).toList();
        var batch = dryRun ? null : batches.viewOf(member, batchId).orElseThrow();
        return new ImportResult(
                report.format(),
                name,
                account.details().serverUtcOffsetMinutes(),
                loginMatches,
                counts(views),
                views,
                batch);
    }

    /** One page of the caller's batches, newest first, of one account when {@code accountId} is set. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public ImportBatchPage listMyImports(UUID member, @Nullable UUID accountId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        return new ImportBatchPage(
                batches.page(member, accountId, page, size), page, size, batches.count(member, accountId));
    }

    /** The caller's batch with its report and how many of its created Trades now hold a plan, a review or images. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public ImportDetail getMyImport(UUID member, UUID id) {
        var view = batches.viewOf(member, id).orElseThrow(ImportTrades::notFound);
        var batch = batches.findOwned(member, id).orElseThrow(ImportTrades::notFound);
        var created = trades.idsImportedBy(member, id);
        var withNotes = new HashSet<UUID>();
        if (!created.isEmpty()) {
            notes.orderedStream().forEach(probe -> withNotes.addAll(probe.withNotes(member, created)));
        }
        withNotes.retainAll(created);
        var rows = batch.report().stream().map(ImportReportRowView::of).toList();
        return new ImportDetail(view, rows, withNotes.size());
    }

    /**
     * Deletes the Trades the batch created, with their child rows; Trades it updated stay as they are. Every
     * {@link TradeDeletionHook} runs first with the created Trades' ids, in the same transaction, as for
     * {@code TradeService#deleteTrade} (JRN-06: image bytes and files). The batch stays listed as undone; a second undo
     * is {@code 409 IMPORT_ALREADY_UNDONE}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public UndoResult undoImport(UUID member, UUID id) {
        var batch = batches.findOwnedForUpdate(member, id).orElseThrow(ImportTrades::notFound);
        try {
            batch.undo(clock.instant());
        } catch (ImportAlreadyUndoneException undone) {
            throw new BusinessException(ImportErrorCode.IMPORT_ALREADY_UNDONE, undone.getMessage());
        }
        var created = trades.idsImportedBy(member, id);
        if (!created.isEmpty()) {
            deletionHooks.orderedStream().forEach(hook -> hook.deleting(member, created));
        }
        var deleted = trades.deleteImportedBy(member, id);
        batches.markUndone(batch, member.toString());
        return new UndoResult(deleted.size());
    }

    /** What the import does with one row: the Trade to create or update (null when refused) and the row's view. */
    private record Planned(ReportRow row, Trade trade, long version, RowOutcome outcome, ImportRowView view) {}

    private List<Planned> plan(UUID member, TradingAccount account, ParsedReport report, UUID batchId, Instant now) {
        var bySymbol = instrumentsBySymbol(member);
        var positionIds = report.rows().stream()
                .map(ReportRow::positionId)
                .filter(Objects::nonNull)
                .map(String::strip)
                .distinct()
                .toList();
        var existing = trades.findByPositions(member, account.id(), positionIds);
        var seen = new HashSet<String>();
        var planned = new ArrayList<Planned>();
        for (var row : report.rows()) {
            planned.add(planRow(member, account, row, bySymbol, existing, seen, batchId, now));
        }
        return planned;
    }

    private Planned planRow(
            UUID member,
            TradingAccount account,
            ReportRow row,
            Map<String, Instrument> bySymbol,
            Map<String, Trade> existing,
            HashSet<String> seen,
            UUID batchId,
            Instant now) {
        var offset = account.details().serverUtcOffsetMinutes();
        String positionId = null;
        Direction direction = null;
        Instant openedAt = null;
        Instant closedAt = null;
        try {
            positionId = ReportValues.positionId(row.positionId());
            if (!seen.add(positionId)) {
                throw new RowRefusedException("This position appears more than once in the report.");
            }
            direction = ReportValues.direction(row.type());
            openedAt = ReportValues.time("Time", row.openTime(), offset);
            if (row.closeTime() == null && row.closePrice() == null) {
                throw new RowRefusedException("The position is not closed; only closed positions are imported.");
            }
            closedAt = ReportValues.time("The close time", row.closeTime(), offset);
            var instrument = bySymbol.get(
                    row.symbol() == null ? "" : row.symbol().strip().toLowerCase(Locale.ROOT));
            if (instrument == null) {
                throw new RowRefusedException("Unknown instrument \"" + Objects.toString(row.symbol(), "")
                        + "\"; add it on the Instruments page and import again.");
            }
            var spec = instrument.spec();
            var digits = spec.digits();
            var execution = new Execution(
                    openedAt,
                    TradeNumbers.price("Price", ReportValues.number(row.openPrice()), digits),
                    TradeNumbers.size("Volume", ReportValues.number(row.volume())),
                    null,
                    null,
                    TradeNumbers.optionalPrice("S / L", ReportValues.level(row.stopLoss()), digits),
                    TradeNumbers.optionalPrice("T / P", ReportValues.level(row.takeProfit()), digits));
            var exit = new ExitDraft(
                    closedAt,
                    TradeNumbers.price("The close price", ReportValues.number(row.closePrice()), digits),
                    execution.size(),
                    required("Profit", row.profit()));
            var commission = TradeNumbers.money("Commission", ReportValues.number(row.commission()));
            var swap = TradeNumbers.money("Swap", ReportValues.number(row.swap()));
            var found = existing.get(positionId);
            if (found != null) {
                var version = found.version();
                found.reimport(execution, exit, commission, swap, spec, now);
                return planned(row, found, version, RowOutcome.UPDATE, positionId, direction);
            }
            var terms = new TradeTerms(
                    account.id(), instrument.id(), null, direction, null, null, commission, swap, List.of());
            var trade = Trade.imported(Ids.newId(), member, terms, execution, exit, batchId, positionId, spec, now);
            return planned(row, trade, 0, RowOutcome.CREATE, positionId, direction);
        } catch (RowRefusedException
                | TradeRejectedException
                | TradeExitsInvalidException
                | TradeTransitionException refused) {
            var view = new ImportRowView(
                    row.line(),
                    positionId != null ? positionId : shorten(row.positionId()),
                    shorten(row.symbol()),
                    direction,
                    openedAt,
                    closedAt,
                    volume(row.volume()),
                    RowOutcome.REFUSED,
                    refused.getMessage());
            return new Planned(row, null, 0, RowOutcome.REFUSED, view);
        }
    }

    private static Planned planned(
            ReportRow row, Trade trade, long version, RowOutcome outcome, String positionId, Direction direction) {
        var view = new ImportRowView(
                row.line(),
                positionId,
                shorten(row.symbol()),
                direction,
                trade.execution().openedAt(),
                trade.closedAt(),
                Decimals.format(trade.execution().size()),
                outcome,
                null);
        return new Planned(row, trade, version, outcome, view);
    }

    /**
     * Updates first (an update that lost to the owner's own edit is refused instead), then the batch with its final
     * report, then the created Trades, which reference it; then each created Trade's entry goes to the entry hooks in
     * entry order (decision 26).
     */
    private void write(
            UUID member,
            TradingAccount account,
            ParsedReport report,
            String fileName,
            UUID batchId,
            List<Planned> rows,
            Instant now) {
        var actor = member.toString();
        for (var i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.outcome() == RowOutcome.UPDATE && !trades.update(row.trade(), row.version(), actor)) {
                var view = row.view();
                rows.set(
                        i,
                        new Planned(
                                row.row(),
                                null,
                                0,
                                RowOutcome.REFUSED,
                                new ImportRowView(
                                        view.line(),
                                        view.positionId(),
                                        view.symbol(),
                                        view.direction(),
                                        view.openedAt(),
                                        view.closedAt(),
                                        view.volume(),
                                        RowOutcome.REFUSED,
                                        "The trade changed while importing; import the report again.")));
            }
        }
        var lines = rows.stream()
                .map(row -> new ReportLine(
                        row.view().line(),
                        row.view().positionId(),
                        row.outcome(),
                        row.view().reason()))
                .toList();
        batches.insert(
                new ImportBatch(batchId, member, account.id(), report.format(), fileName, lines, now, null), actor);
        var created = rows.stream()
                .filter(row -> row.outcome() == RowOutcome.CREATE)
                .map(Planned::trade)
                .toList();
        created.forEach(trade -> trades.insert(trade, actor));
        created.stream()
                .sorted(Comparator.comparing((Trade trade) -> trade.execution().openedAt())
                        .thenComparing(Trade::externalPositionId))
                .map(trade ->
                        new TradeEntered(member, trade.id(), trade.execution().openedAt(), trade.source()))
                .forEach(event -> entryHooks.orderedStream().forEach(hook -> hook.entered(event)));
    }

    private Map<String, Instrument> instrumentsBySymbol(UUID member) {
        var bySymbol = new HashMap<String, Instrument>();
        for (var page = 0; ; page++) {
            var items = instruments.page(member, page, INSTRUMENT_PAGE);
            items.forEach(item -> bySymbol.put(item.spec().symbol().toLowerCase(Locale.ROOT), item));
            if (items.size() < INSTRUMENT_PAGE) {
                return bySymbol;
            }
        }
    }

    private TradingAccount account(UUID member, UUID id) {
        return accounts.find(member, id)
                .orElseThrow(() -> new BusinessException(
                        AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND, "Trading account not found."));
    }

    private static ParsedReport read(byte[] content) {
        try {
            return ReportReader.read(content);
        } catch (ReportRejectedException rejected) {
            var code =
                    switch (rejected.reason()) {
                        case TOO_LARGE -> ImportErrorCode.IMPORT_FILE_TOO_LARGE;
                        case FORMAT_UNKNOWN -> ImportErrorCode.IMPORT_FORMAT_UNKNOWN;
                        case LAYOUT_UNKNOWN -> ImportErrorCode.IMPORT_LAYOUT_UNKNOWN;
                    };
            throw new BusinessException(code, rejected.getMessage());
        }
    }

    private static BigDecimal required(String column, String raw) {
        var text = ReportValues.number(raw);
        if (text == null) {
            throw new RowRefusedException(column + " is empty.");
        }
        return TradeNumbers.money(column, text);
    }

    private static ImportCounts counts(List<ImportRowView> rows) {
        var created = 0;
        var updated = 0;
        var refused = 0;
        for (var row : rows) {
            switch (row.outcome()) {
                case CREATE -> created++;
                case UPDATE -> updated++;
                case REFUSED -> refused++;
            }
        }
        return new ImportCounts(created, updated, refused);
    }

    private static String volume(String raw) {
        var text = ReportValues.number(raw);
        return text == null ? null : shorten(text);
    }

    private static String shorten(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        var text = raw.strip();
        return text.length() > 64 ? text.substring(0, 64) : text;
    }

    private static BusinessException notFound() {
        return new BusinessException(ImportErrorCode.IMPORT_NOT_FOUND, "Import not found.");
    }
}
