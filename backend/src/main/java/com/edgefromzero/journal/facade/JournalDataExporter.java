package com.edgefromzero.journal.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.journal.account.application.TradingAccountExport;
import com.edgefromzero.journal.image.application.TradeImageExport;
import com.edgefromzero.journal.importing.application.ImportBatchExport;
import com.edgefromzero.journal.instrument.application.InstrumentExport;
import com.edgefromzero.journal.mistake.application.MistakeExport;
import com.edgefromzero.journal.plan.application.TradePlanExport;
import com.edgefromzero.journal.review.application.TradeReviewExport;
import com.edgefromzero.journal.rule.application.RuleAlertExport;
import com.edgefromzero.journal.settings.application.JournalSettingsData;
import com.edgefromzero.journal.setup.application.SetupExport;
import com.edgefromzero.journal.share.application.SharedTradeExport;
import com.edgefromzero.journal.trade.application.TradeExport;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewExport;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The journal section of a data export ({@code journal.json}, IDN-12, Phase 3 plan decision 32): {@code {"accounts":
 * [...], "instruments": [...], "setups": [...], "trades": [...]}} with each Trading account (no login hash) by name and
 * each Instrument by symbol (JRN-01), each Setup by name (JRN-04), each Trade with its Exits and Tags, newest entry
 * first (JRN-02), each Import batch with its report, newest first (JRN-03),
 * each Plan with its checklist answers by Trade id and the stored settings or null (JRN-05),
 * each Trade image's metadata with its key or link, without the file (JRN-06),
 * each Mistake with the Trades that have it and their costs (JRN-09),
 * each Review by Trade id with its lesson Post's id (JRN-08),
 * each Rule alert with its Trade id, rule and limit, newest first (JRN-13),
 * each Shared trade with its projection, status and times, newest first (JRN-15),
 * each Weekly review with its snapshot, texts and completion, newest week first (JRN-11).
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
    private final TradePlanExport plans;
    private final JournalSettingsData settings;
    private final TradeImageExport images;
    private final MistakeExport mistakes;
    private final TradeReviewExport reviews;
    private final RuleAlertExport ruleAlerts;
    private final SharedTradeExport shares;
    private final WeeklyReviewExport weeklyReviews;

    JournalDataExporter(
            TradingAccountExport accounts,
            InstrumentExport instruments,
            SetupExport setups,
            TradeExport trades,
            ImportBatchExport imports,
            TradePlanExport plans,
            JournalSettingsData settings,
            TradeImageExport images,
            MistakeExport mistakes,
            TradeReviewExport reviews,
            RuleAlertExport ruleAlerts,
            SharedTradeExport shares,
            WeeklyReviewExport weeklyReviews) {
        this.accounts = accounts;
        this.instruments = instruments;
        this.setups = setups;
        this.trades = trades;
        this.imports = imports;
        this.plans = plans;
        this.settings = settings;
        this.images = images;
        this.mistakes = mistakes;
        this.reviews = reviews;
        this.ruleAlerts = ruleAlerts;
        this.shares = shares;
        this.weeklyReviews = weeklyReviews;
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
        data.put("plans", plans.plansOf(userId));
        data.put("settings", settings.settingsOf(userId));
        data.put("images", images.imagesOf(userId)); // metadata and keys only, the files stay out (JRN-06)
        data.put("mistakes", mistakes.mistakesOf(userId));
        data.put("reviews", reviews.reviewsOf(userId));
        data.put("ruleAlerts", ruleAlerts.ruleAlertsOf(userId));
        data.put("shares", shares.sharesOf(userId)); // the posted copies (JRN-15)
        data.put("weeklyReviews", weeklyReviews.weeklyReviewsOf(userId));
        return ExportPart.of(data);
    }
}
