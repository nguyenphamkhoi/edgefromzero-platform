package com.edgefromzero.journal.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.journal.account.application.TradingAccountExport;
import com.edgefromzero.journal.importing.application.ImportBatchExport;
import com.edgefromzero.journal.instrument.application.InstrumentExport;
import com.edgefromzero.journal.setup.application.SetupExport;
import com.edgefromzero.journal.trade.application.TradeExport;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The journal section of a data export ({@code journal.json}, IDN-12, Phase 3 plan decision 32): {@code {"accounts":
 * [...], "instruments": [...], "setups": [...], "trades": [...]}} with each Trading account (no login hash) by name and
 * each Instrument by symbol (JRN-01), each Setup by name (JRN-04), each Trade with its Exits and Tags, newest entry
 * first (JRN-02), each Import batch with its report, newest first (JRN-03).
 * Each later feature adds its part as one line of {@link #export} and, for its files, to the part's file list. Reads
 * only.
 */
@Component
public class JournalDataExporter implements PersonalDataExporter {

    public static final String SECTION = "journal";

    private final TradingAccountExport accounts;
    private final InstrumentExport instruments;
    private final SetupExport setups;
    private final TradeExport trades;
    private final ImportBatchExport imports;

    JournalDataExporter(
            TradingAccountExport accounts,
            InstrumentExport instruments,
            SetupExport setups,
            TradeExport trades,
            ImportBatchExport imports) {
        this.accounts = accounts;
        this.instruments = instruments;
        this.setups = setups;
        this.trades = trades;
        this.imports = imports;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        var data = new LinkedHashMap<String, Object>();
        data.put("accounts", accounts.accountsOf(userId));
        data.put("instruments", instruments.instrumentsOf(userId));
        data.put("setups", setups.setupsOf(userId));
        data.put("trades", trades.tradesOf(userId));
        data.put("imports", imports.batchesOf(userId));
        return ExportPart.of(data);
    }
}
