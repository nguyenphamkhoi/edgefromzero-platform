package com.edgefromzero.journal.deletion.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.journal.account.application.TradingAccountErasure;
import com.edgefromzero.journal.image.application.TradeImageErasure;
import com.edgefromzero.journal.importing.application.ImportBatchErasure;
import com.edgefromzero.journal.instrument.application.InstrumentErasure;
import com.edgefromzero.journal.mistake.application.MistakeErasure;
import com.edgefromzero.journal.plan.application.TradePlanErasure;
import com.edgefromzero.journal.review.application.TradeReviewErasure;
import com.edgefromzero.journal.rule.application.RuleAlertErasure;
import com.edgefromzero.journal.settings.application.JournalSettingsData;
import com.edgefromzero.journal.setup.application.SetupErasure;
import com.edgefromzero.journal.share.application.SharedTradeErasure;
import com.edgefromzero.journal.trade.application.TradeErasure;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewErasure;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code journal.account-deletion} (Phase 3 plan decision 32, ARCHITECTURE 6.4): on {@code identity.user.deleted} every
 * journal row of the account is deleted, in one transaction with the inbox row, so a duplicate delivery has no extra
 * effect. Each later feature adds its erasure as one line of {@link #onDeleted}, above the tables it references (a
 * Trade before its account and Instrument), and its files after the commit.
 */
@Component
public class JournalAccountDeletion {

    public static final String NAME = "journal.account-deletion";

    private final TradingAccountErasure accounts;
    private final InstrumentErasure instruments;
    private final SetupErasure setups;
    private final TradeErasure trades;
    private final ImportBatchErasure imports;
    private final TradePlanErasure plans;
    private final JournalSettingsData settings;
    private final TradeImageErasure images;
    private final MistakeErasure mistakes;
    private final TradeReviewErasure reviews;
    private final RuleAlertErasure ruleAlerts;
    private final SharedTradeErasure shares;
    private final WeeklyReviewErasure weeklyReviews;

    JournalAccountDeletion(
            TradingAccountErasure accounts,
            InstrumentErasure instruments,
            SetupErasure setups,
            TradeErasure trades,
            ImportBatchErasure imports,
            TradePlanErasure plans,
            JournalSettingsData settings,
            TradeImageErasure images,
            MistakeErasure mistakes,
            TradeReviewErasure reviews,
            RuleAlertErasure ruleAlerts,
            SharedTradeErasure shares,
            WeeklyReviewErasure weeklyReviews) {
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

    @EventSubscriber(name = NAME, patterns = "identity.user.deleted", schema = "journal")
    public void onDeleted(EventEnvelope event) {
        var userId = event.payload().path("userId").asText(null);
        if (userId == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no userId");
        }
        var member = UUID.fromString(userId);
        // Children first: later features add the rows that reference accounts, Instruments and Setups above these
        // lines.
        shares.eraseOf(member); // unshares first (journal.trade.unshared, JRN-15), then deletes the rows
        plans.eraseOf(member); // with their checklist answers; before the Trades
        reviews.eraseOf(member); // before the Trades
        settings.eraseOf(member);
        images.eraseOf(member); // with the storage usage; the files after the commit
        mistakes.eraseOf(member); // trade_mistakes, then Mistakes; before Trades
        ruleAlerts.eraseOf(member); // before Trades
        weeklyReviews.eraseOf(member); // no foreign key: the best and worst Trade ids are plain UUIDs
        trades.eraseOf(member); // with their Exits and Tags; before accounts, Instruments and Setups
        imports.eraseOf(member); // Import batches: after the Trades that reference them, before the accounts
        accounts.eraseOf(member);
        instruments.eraseOf(member);
        setups.eraseOf(member);
    }
}
