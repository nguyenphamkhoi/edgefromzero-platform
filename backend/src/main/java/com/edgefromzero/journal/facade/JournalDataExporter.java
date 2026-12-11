package com.edgefromzero.journal.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.journal.account.application.TradingAccountExport;
import com.edgefromzero.journal.instrument.application.InstrumentExport;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The journal section of a data export ({@code journal.json}, IDN-12, Phase 3 plan decision 32): {@code {"accounts":
 * [...], "instruments": [...]}} with each Trading account (no login hash) by name and each Instrument by symbol (JRN-01).
 * Each later feature adds its part as one line of {@link #export} and, for its files, to the part's file list. Reads
 * only.
 */
@Component
public class JournalDataExporter implements PersonalDataExporter {

    public static final String SECTION = "journal";

    private final TradingAccountExport accounts;
    private final InstrumentExport instruments;

    JournalDataExporter(TradingAccountExport accounts, InstrumentExport instruments) {
        this.accounts = accounts;
        this.instruments = instruments;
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
        return ExportPart.of(data);
    }
}
