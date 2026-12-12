package com.edgefromzero.journal.export.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.export.domain.CsvWriter;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-14: the signed-in Member downloads the Trades of a {@link TradeFilter} (decision 11, any status) as a CSV file with
 * every field (decision 31), newest entry first. Only the caller's own rows ({@code user_id = :sub}), whatever the
 * caller's roles; nothing is stored, not audited, no event. At most {@value #MAX_ROWS} Trades, counted before anything
 * is written ({@code 400 EXPORT_TOO_LARGE}). One read-only transaction at {@code REPEATABLE READ}, so the count, the
 * Trades and their children are one snapshot; the rows stream from one query and their children are read per batch of
 * {@value #BATCH_SIZE}.
 */
@Service
public class TradeCsvExport {

    public static final int MAX_ROWS = 20_000;
    static final int BATCH_SIZE = 500;

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final TradeCsvStore store;
    private final MemberTimeZones zones;
    private final Clock clock;

    public TradeCsvExport(TradeCsvStore store, MemberTimeZones zones, Clock clock) {
        this.store = store;
        this.zones = zones;
        this.clock = clock;
    }

    /**
     * Writes the CSV of the caller's Trades matching {@code filter} to {@code target}, opened as
     * {@code journal-trades-<yyyy-MM-dd>.csv} (today in the Member's time zone) once the count is allowed.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void exportMyTrades(UUID member, TradeFilter filter, CsvTarget target) {
        if (store.count(member, filter) > MAX_ROWS) {
            throw new BusinessException(
                    TradeExportErrorCode.EXPORT_TOO_LARGE,
                    "At most " + MAX_ROWS + " trades can be exported at once; narrow the filter.");
        }
        var zone = zones.of(Set.of(member)).getOrDefault(member, ZoneOffset.UTC);
        var fileName = "journal-trades-" + FILE_DATE.format(clock.instant().atZone(zone)) + ".csv";
        try {
            var csv = new CsvWriter(
                    new BufferedWriter(new OutputStreamWriter(target.open(fileName), StandardCharsets.UTF_8)));
            csv.bom();
            csv.row(TradeCsvColumns.HEADER);
            store.stream(member, filter, BATCH_SIZE, batch -> {
                try {
                    for (var row : batch) {
                        csv.row(TradeCsvColumns.cells(row, zone));
                    }
                    csv.flush();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            csv.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
