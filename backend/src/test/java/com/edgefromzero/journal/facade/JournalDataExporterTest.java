package com.edgefromzero.journal.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.journal.account.FakeTradingAccountStore;
import com.edgefromzero.journal.account.application.AccountCommand;
import com.edgefromzero.journal.account.application.ExportedTradingAccount;
import com.edgefromzero.journal.account.application.ManageTradingAccounts;
import com.edgefromzero.journal.account.application.TradingAccountExport;
import com.edgefromzero.journal.image.FakeTradeImageStore;
import com.edgefromzero.journal.image.application.TradeImageExport;
import com.edgefromzero.journal.importing.FakeImportBatchStore;
import com.edgefromzero.journal.importing.application.ImportBatchExport;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import com.edgefromzero.journal.instrument.application.ExportedInstrument;
import com.edgefromzero.journal.instrument.application.InstrumentDefaults;
import com.edgefromzero.journal.instrument.application.InstrumentExport;
import com.edgefromzero.journal.mistake.FakeMistakeStore;
import com.edgefromzero.journal.mistake.application.MistakeExport;
import com.edgefromzero.journal.plan.FakeTradePlanStore;
import com.edgefromzero.journal.plan.application.TradePlanExport;
import com.edgefromzero.journal.review.FakeTradeReviewStore;
import com.edgefromzero.journal.review.application.TradeReviewExport;
import com.edgefromzero.journal.rule.FakeRuleAlertStore;
import com.edgefromzero.journal.rule.application.RuleAlertExport;
import com.edgefromzero.journal.settings.FakeJournalSettingsStore;
import com.edgefromzero.journal.settings.application.JournalSettingsData;
import com.edgefromzero.journal.setup.FakeSetupStore;
import com.edgefromzero.journal.setup.application.SetupExport;
import com.edgefromzero.journal.setup.application.SetupView;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.edgefromzero.journal.share.FakeSharedTradeStore;
import com.edgefromzero.journal.share.application.SharedTradeExport;
import com.edgefromzero.journal.trade.FakeTradeStore;
import com.edgefromzero.journal.trade.application.TradeExport;
import com.edgefromzero.journal.weeklyreview.FakeWeeklyReviewStore;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewExport;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalDataExporterTest {

    @SuppressWarnings("unchecked")
    @Test
    void export_member_holdsTheirAccountsInstrumentsAndSetupsOnly() {
        var accounts = new FakeTradingAccountStore();
        var instruments = new FakeInstrumentStore();
        var manage = new ManageTradingAccounts(accounts, new InstrumentDefaults(instruments), Clock.systemUTC());
        var ada = UUID.randomUUID();
        manage.createTradingAccount(ada, new AccountCommand("Main", null, "MT5", "DEMO", "USD", 0, "100"));
        manage.createTradingAccount(UUID.randomUUID(), new AccountCommand("Other", null, "MT5", "DEMO", "USD", 0, "1"));
        var setups = new FakeSetupStore();
        setups.insert(setup(ada, "Breakout"), "test");
        setups.insert(setup(UUID.randomUUID(), "Other"), "test");
        var exporter = new JournalDataExporter(
                new TradingAccountExport(accounts),
                new InstrumentExport(instruments),
                new SetupExport(setups),
                new TradeExport(new FakeTradeStore()),
                new ImportBatchExport(new FakeImportBatchStore()),
                new TradePlanExport(new FakeTradePlanStore(new FakeTradeStore())),
                new JournalSettingsData(new FakeJournalSettingsStore()),
                new TradeImageExport(new FakeTradeImageStore()),
                new MistakeExport(new FakeMistakeStore()),
                new TradeReviewExport(new FakeTradeReviewStore()),
                new RuleAlertExport(new FakeRuleAlertStore()),
                new SharedTradeExport(new FakeSharedTradeStore()),
                new WeeklyReviewExport(new FakeWeeklyReviewStore()));

        var part = exporter.export(ada);

        assertThat(exporter.section()).isEqualTo("journal");
        var data = (Map<String, Object>) part.data();
        assertThat(data)
                .containsOnlyKeys(
                        "accounts",
                        "instruments",
                        "setups",
                        "trades",
                        "imports",
                        "plans",
                        "settings",
                        "images",
                        "mistakes",
                        "reviews",
                        "ruleAlerts",
                        "shares",
                        "weeklyReviews");
        assertThat((List<?>) data.get("trades")).isEmpty();
        assertThat((List<?>) data.get("reviews")).isEmpty();
        assertThat((List<?>) data.get("imports")).isEmpty();
        assertThat((List<?>) data.get("plans")).isEmpty();
        assertThat(data.get("settings")).isNull();
        assertThat((List<?>) data.get("images")).isEmpty();
        assertThat((List<?>) data.get("ruleAlerts")).isEmpty();
        assertThat((List<?>) data.get("shares")).isEmpty();
        assertThat((List<?>) data.get("weeklyReviews")).isEmpty();
        assertThat((List<ExportedTradingAccount>) data.get("accounts"))
                .extracting(ExportedTradingAccount::name)
                .containsExactly("Main");
        assertThat((List<ExportedInstrument>) data.get("instruments")).hasSize(7);
        assertThat((List<SetupView>) data.get("setups")).singleElement().satisfies(s -> {
            assertThat(s.name()).isEqualTo("Breakout");
            assertThat(s.timeframes()).containsExactly(Timeframe.H1);
            assertThat(s.rules()).containsExactly("Wait for the close", "Retest holds");
        });
        assertThat(part.files()).isEmpty();
    }

    private static Setup setup(UUID owner, String name) {
        var details =
                SetupDetails.of(name, null, List.of("H1"), List.of("Wait for the close", "Retest holds"), List.of());
        return Setup.create(UUID.randomUUID(), owner, details, Instant.parse("2026-12-01T00:00:00Z"));
    }
}
