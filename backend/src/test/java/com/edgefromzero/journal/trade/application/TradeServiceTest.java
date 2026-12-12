package com.edgefromzero.journal.trade.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.account.FakeTradingAccountStore;
import com.edgefromzero.journal.account.domain.AccountDetails;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import com.edgefromzero.journal.plan.FakeTradePlanStore;
import com.edgefromzero.journal.plan.application.PlanCommand;
import com.edgefromzero.journal.plan.domain.TradePlan;
import com.edgefromzero.journal.settings.FakeJournalSettingsStore;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import com.edgefromzero.journal.setup.application.ActiveFilter;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import com.edgefromzero.journal.trade.FakeTradeStore;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** The application rules of JRN-02 with in-memory stores, and the {@link TradeEntryHook} for JRN-13. */
class TradeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant ENTRY = Instant.parse("2026-12-10T08:00:00Z");

    private final FakeTradeStore trades = new FakeTradeStore();
    private final FakeTradingAccountStore accounts = new FakeTradingAccountStore();
    private final FakeInstrumentStore instruments = new FakeInstrumentStore();
    private final InMemorySetups setups = new InMemorySetups();
    private final FakeTradePlanStore plans = new FakeTradePlanStore(trades);
    private final FakeJournalSettingsStore settings = new FakeJournalSettingsStore();
    private final List<TradeEntered> entered = new ArrayList<>();
    private final List<List<UUID>> deleting = new ArrayList<>();
    private final UUID ada = UUID.randomUUID();
    private TradeService service;
    private UUID account;
    private UUID instrument;

    @BeforeEach
    void setUp() {
        var factory = new DefaultListableBeanFactory();
        factory.registerSingleton("recordingHook", (TradeEntryHook) entered::add);
        factory.registerSingleton(
                "recordingDeletionHook", (TradeDeletionHook) (userId, ids) -> deleting.add(List.copyOf(ids)));
        service = new TradeService(
                trades,
                accounts,
                instruments,
                setups,
                factory.getBeanProvider(TradeEntryHook.class),
                plans,
                settings,
                factory.getBeanProvider(TradeDeletionHook.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
        account = account(false);
        var xau = Instrument.create(
                UUID.randomUUID(), ada, InstrumentSpec.of("XAUUSD", "100", "0.01", "1", 2, "USD"), NOW);
        instruments.put(xau);
        instrument = xau.id();
    }

    private UUID account(boolean archived) {
        var created = TradingAccount.create(
                UUID.randomUUID(), ada, AccountDetails.of("Main", null, "MT5", "DEMO", "USD", 0, "100"), NOW);
        if (archived) {
            created.change(created.details(), true, NOW);
        }
        accounts.put(created);
        return created.id();
    }

    private UUID setup(boolean active) {
        var setup = new Setup(
                UUID.randomUUID(),
                ada,
                SetupDetails.of("Breakout", null, List.of("H1"), List.of(), List.of()),
                active,
                NOW,
                NOW,
                0);
        setups.rows.put(setup.id(), setup);
        return setup.id();
    }

    private TradeCommand open(UUID setupId) {
        return new TradeCommand(
                account,
                instrument,
                setupId,
                "LONG",
                "H1",
                null,
                ENTRY,
                "2000.00",
                "1",
                "1990.00",
                null,
                null,
                null,
                "-2",
                "0",
                List.of("London"));
    }

    private TradeCommand planned() {
        return new TradeCommand(
                account,
                instrument,
                null,
                "SHORT",
                null,
                new TradeCommand.Planned("2000", "2010", null, "1"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "0",
                "0",
                List.of());
    }

    private static TradeCommand.ExitCommand exit(String price, String size) {
        return new TradeCommand.ExitCommand(ENTRY.plusSeconds(600), price, size, null);
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void createTrade_open_runsTheEntryHookOnce() {
        var view = service.createTrade(ada, "OPEN", open(null), List.of(), null);

        assertThat(view.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(view.tags()).containsExactly("london");
        assertThat(view.initialRisk()).isEqualTo("1000");
        assertThat(view.planVsExecution().entry().actual()).isEqualTo("2000");
        assertThat(entered).containsExactly(new TradeEntered(ada, view.id(), ENTRY, TradeSource.MANUAL));
    }

    @Test
    void createTrade_closed_computesTheResultsAndRunsTheHook() {
        var view = service.createTrade(ada, "CLOSED", open(null), List.of(exit("2010.00", "1")), null);

        assertThat(view.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(view.grossResult()).isEqualTo("1000");
        assertThat(view.netResult()).isEqualTo("998");
        assertThat(view.rMultiple()).isEqualTo("1");
        assertThat(view.durationSeconds()).isEqualTo(600L);
        assertThat(entered).hasSize(1);
    }

    @Test
    void createTrade_closedWithPartialExits_isValidationFailed() {
        assertCode(
                () -> service.createTrade(ada, "CLOSED", open(null), List.of(exit("2010", "0.5")), null),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(entered).isEmpty();
    }

    @Test
    void createTrade_plannedThenOpened_runsTheHookAtTheOpening() {
        var view = service.createTrade(ada, "PLANNED", planned(), List.of(), null);
        assertThat(entered).isEmpty();

        var opened = service.openTrade(
                ada, view.id(), view.version(), new TradeCommand.OpenCommand(ENTRY, "2001", "1", "2011", null));

        assertThat(opened.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(opened.version()).isEqualTo(view.version() + 1);
        assertThat(entered).extracting(TradeEntered::tradeId).containsExactly(view.id());
    }

    private static PlanCommand plan(String thesis, String invalidation, Integer confidence) {
        return new PlanCommand(
                thesis, List.of("Session open"), null, null, invalidation, confidence, List.of(), null, List.of());
    }

    @Test
    void openTrade_planRequiredWithoutCompletePlan_isTradePlanRequiredAndRunsNoHook() {
        settings.rows.put(ada, new JournalSettings(true, 30, 3));
        var view = service.createTrade(ada, "PLANNED", planned(), List.of(), plan("Breakout", null, 4));
        var entry = new TradeCommand.OpenCommand(ENTRY, "2001", "1", "2011", null);

        assertCode(() -> service.openTrade(ada, view.id(), view.version(), entry), TradeErrorCode.TRADE_PLAN_REQUIRED);
        assertThat(entered).isEmpty();
        assertThat(trades.findOwned(ada, view.id()).orElseThrow().status()).isEqualTo(TradeStatus.PLANNED);

        plans.save(withComplete(view.id()));
        var opened = service.openTrade(ada, view.id(), view.version(), entry);

        assertThat(opened.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(entered).hasSize(1);
    }

    private TradePlan withComplete(UUID tradeId) {
        return TradePlan.written(
                tradeId, ada, plan("Breakout", "Close below 1990", 4).details(), NOW);
    }

    @Test
    void createTrade_openWithPlanRequired_needsACompletePlanInTheSameRequest() {
        settings.rows.put(ada, new JournalSettings(true, 30, 3));

        assertCode(
                () -> service.createTrade(ada, "OPEN", open(null), List.of(), null),
                TradeErrorCode.TRADE_PLAN_REQUIRED);
        assertCode(
                () -> service.createTrade(ada, "OPEN", open(null), List.of(), plan("Breakout", "Below 1990", null)),
                TradeErrorCode.TRADE_PLAN_REQUIRED);
        assertThat(trades.findAllOf(ada)).isEmpty();
        assertThat(plans.rows).isEmpty();

        var view = service.createTrade(ada, "OPEN", open(null), List.of(), plan("Breakout", "Below 1990", 3));

        assertThat(plans.rows.get(view.id()).details().complete()).isTrue();
        assertThat(entered).hasSize(1);
    }

    @Test
    void createTrade_closedOrSettingOff_needsNoPlan() {
        settings.rows.put(ada, new JournalSettings(true, 30, 3));
        var closed = service.createTrade(ada, "CLOSED", open(null), List.of(exit("2010", "1")), null);
        settings.rows.put(ada, JournalSettings.DEFAULTS);
        var open = service.createTrade(ada, "OPEN", open(null), List.of(), null);

        assertThat(closed.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(open.status()).isEqualTo(TradeStatus.OPEN);
        assertThat(plans.rows).isEmpty();
    }

    @Test
    void createTrade_withAnInvalidPlan_isValidationFailedAndStoresNothing() {
        var invalid = new PlanCommand(null, List.of(), null, null, null, 6, List.of(), null, List.of());

        assertCode(
                () -> service.createTrade(ada, "PLANNED", planned(), List.of(), invalid),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(trades.findAllOf(ada)).isEmpty();
    }

    @Test
    void replaceTradeExits_closingAnOpenTrade_runsNoHook() {
        var view = service.createTrade(ada, "OPEN", open(null), List.of(), null);
        entered.clear();

        var closed = service.replaceTradeExits(ada, view.id(), view.version(), List.of(exit("1990", "1")));

        assertThat(closed.status()).isEqualTo(TradeStatus.CLOSED);
        assertThat(closed.rMultiple()).isEqualTo("-1");
        assertThat(entered).isEmpty();
    }

    @Test
    void createTrade_plannedWithExecutionFields_isValidationFailed() {
        var command = planned();
        var withEntry = new TradeCommand(
                command.accountId(),
                command.instrumentId(),
                null,
                "SHORT",
                null,
                command.planned(),
                ENTRY,
                null,
                null,
                null,
                null,
                null,
                null,
                "0",
                "0",
                List.of());

        assertCode(
                () -> service.createTrade(ada, "PLANNED", withEntry, List.of(), null),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> service.createTrade(ada, "CANCELLED", planned(), List.of(), null),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createTrade_archivedAccountOrRetiredSetup_isConflict() {
        var archived = account(true);
        var onArchived = new TradeCommand(
                archived,
                instrument,
                null,
                "LONG",
                null,
                null,
                ENTRY,
                "2000",
                "1",
                null,
                null,
                null,
                null,
                "0",
                "0",
                List.of());

        assertCode(
                () -> service.createTrade(ada, "OPEN", onArchived, List.of(), null), TradeErrorCode.ACCOUNT_ARCHIVED);
        assertCode(
                () -> service.createTrade(ada, "OPEN", open(setup(false)), List.of(), null),
                TradeErrorCode.SETUP_RETIRED);
        assertCode(
                () -> service.createTrade(ada, "OPEN", open(UUID.randomUUID()), List.of(), null),
                SetupErrorCode.SETUP_NOT_FOUND);
    }

    @Test
    void updateTrade_keepingARetiredSetup_isAllowedButChoosingOne_isRefused() {
        var breakout = setup(true);
        var view = service.createTrade(ada, "OPEN", open(breakout), List.of(), null);
        setups.rows.get(breakout).edit(setups.rows.get(breakout).details(), false, NOW);

        var kept = service.updateTrade(ada, view.id(), view.version(), open(breakout));

        assertThat(kept.setupId()).isEqualTo(breakout);
        assertThat(kept.version()).isEqualTo(view.version() + 1);
        var retired = setup(false);
        assertCode(
                () -> service.updateTrade(ada, view.id(), kept.version(), open(retired)), TradeErrorCode.SETUP_RETIRED);
    }

    @Test
    void updateTrade_staleVersion_isConflict() {
        var view = service.createTrade(ada, "OPEN", open(null), List.of(), null);

        assertCode(() -> service.updateTrade(ada, view.id(), view.version() + 1, open(null)), CommonErrorCode.CONFLICT);
    }

    @Test
    void deleteTrade_runsTheDeletionHooksFirst_withTheTradeId() {
        var view = service.createTrade(ada, "PLANNED", planned(), List.of(), null);

        service.deleteTrade(ada, view.id());

        assertThat(deleting).containsExactly(List.of(view.id()));
        assertCode(() -> service.getMyTrade(ada, view.id()), TradeErrorCode.TRADE_NOT_FOUND);
    }

    @Test
    void everyCall_onAnotherMembersTrade_isNotFound() {
        var view = service.createTrade(ada, "PLANNED", planned(), List.of(), null);
        var bob = UUID.randomUUID();

        assertCode(() -> service.getMyTrade(bob, view.id()), TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> service.cancelTrade(bob, view.id(), 0), TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> service.deleteTrade(bob, view.id()), TradeErrorCode.TRADE_NOT_FOUND);
        assertThat(service.listMyTrades(bob, TradeFilter.ALL, 0, 20).total()).isZero();
    }

    @Test
    void cancelTrade_thenOpen_isTransitionInvalid() {
        var view = service.createTrade(ada, "PLANNED", planned(), List.of(), null);

        var cancelled = service.cancelTrade(ada, view.id(), view.version());

        assertThat(cancelled.status()).isEqualTo(TradeStatus.CANCELLED);
        assertCode(
                () -> service.openTrade(
                        ada,
                        view.id(),
                        cancelled.version(),
                        new TradeCommand.OpenCommand(ENTRY, "2000", "1", null, null)),
                TradeErrorCode.TRADE_TRANSITION_INVALID);
        assertCode(
                () -> service.replaceTradeExits(ada, view.id(), cancelled.version(), List.of()),
                TradeErrorCode.TRADE_TRANSITION_INVALID);
    }

    @Test
    void replaceTradeExits_moreThanTheSize_isExitsInvalid() {
        var view = service.createTrade(ada, "OPEN", open(null), List.of(), null);

        assertCode(
                () -> service.replaceTradeExits(ada, view.id(), view.version(), List.of(exit("2010", "2"))),
                TradeErrorCode.TRADE_EXITS_INVALID);
    }

    @Test
    void listMyTrades_sizeOutOfRange_isValidationFailed() {
        assertCode(() -> service.listMyTrades(ada, TradeFilter.ALL, 0, 101), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> service.listMyTrades(ada, TradeFilter.ALL, -1, 20), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void exportAndErasure_coverTheOwnersTradesOnly() {
        service.createTrade(ada, "CLOSED", open(null), List.of(exit("2010.00", "1")), null);

        var exported = new TradeExport(trades).tradesOf(ada);

        assertThat(exported).singleElement().satisfies(trade -> {
            assertThat(trade.netResult()).isEqualTo("998");
            assertThat(trade.exits()).hasSize(1);
            assertThat(trade.tags()).containsExactly("london");
        });
        assertThat(new TradeErasure(trades).eraseOf(UUID.randomUUID())).isZero();
        assertThat(new TradeErasure(trades).eraseOf(ada)).isEqualTo(1);
        assertThat(new TradeExport(trades).tradesOf(ada)).isEmpty();
    }

    /** Only {@code findOwned} is used by Trades. */
    private static final class InMemorySetups implements SetupStore {

        final Map<UUID, Setup> rows = new HashMap<>();

        @Override
        public Optional<Setup> findOwned(UUID userId, UUID id) {
            return Optional.ofNullable(rows.get(id))
                    .filter(setup -> setup.userId().equals(userId));
        }

        @Override
        public List<Setup> pageOf(UUID userId, ActiveFilter filter, int page, int size) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long count(UUID userId, ActiveFilter filter) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean nameTaken(UUID userId, String name, UUID exceptId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void insert(Setup setup, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(Setup setup, long expectedVersion, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean delete(UUID userId, UUID id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Setup> findAllOf(UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int deleteAllOf(UUID userId) {
            throw new UnsupportedOperationException();
        }
    }
}
