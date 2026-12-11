package com.edgefromzero.journal.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.journal.account.FakeTradingAccountStore;
import com.edgefromzero.journal.account.application.AccountCommand;
import com.edgefromzero.journal.account.application.ExportedTradingAccount;
import com.edgefromzero.journal.account.application.ManageTradingAccounts;
import com.edgefromzero.journal.account.application.TradingAccountExport;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import com.edgefromzero.journal.instrument.application.ExportedInstrument;
import com.edgefromzero.journal.instrument.application.InstrumentDefaults;
import com.edgefromzero.journal.instrument.application.InstrumentExport;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalDataExporterTest {

    @SuppressWarnings("unchecked")
    @Test
    void export_member_holdsTheirAccountsAndInstrumentsOnly() {
        var accounts = new FakeTradingAccountStore();
        var instruments = new FakeInstrumentStore();
        var manage = new ManageTradingAccounts(accounts, new InstrumentDefaults(instruments), Clock.systemUTC());
        var ada = UUID.randomUUID();
        manage.createTradingAccount(ada, new AccountCommand("Main", null, "MT5", "DEMO", "USD", 0, "100"));
        manage.createTradingAccount(UUID.randomUUID(), new AccountCommand("Other", null, "MT5", "DEMO", "USD", 0, "1"));
        var exporter = new JournalDataExporter(new TradingAccountExport(accounts), new InstrumentExport(instruments));

        var part = exporter.export(ada);

        assertThat(exporter.section()).isEqualTo("journal");
        var data = (Map<String, Object>) part.data();
        assertThat(data).containsOnlyKeys("accounts", "instruments");
        assertThat((List<ExportedTradingAccount>) data.get("accounts"))
                .extracting(ExportedTradingAccount::name)
                .containsExactly("Main");
        assertThat((List<ExportedInstrument>) data.get("instruments")).hasSize(7);
        assertThat(part.files()).isEmpty();
    }
}
