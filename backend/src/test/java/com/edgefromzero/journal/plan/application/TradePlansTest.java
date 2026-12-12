package com.edgefromzero.journal.plan.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.plan.FakeTradePlanStore;
import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.setup.FakeSetupStore;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import com.edgefromzero.journal.trade.FakeTradeStore;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.PlannedLevels;
import com.edgefromzero.journal.trade.domain.Trade;
import com.edgefromzero.journal.trade.domain.TradeTerms;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The application rules of JRN-05's Plan with in-memory stores. */
class TradePlansTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");

    private final FakeTradeStore trades = new FakeTradeStore();
    private final FakeTradePlanStore store = new FakeTradePlanStore(trades);
    private final FakeSetupStore setups = new FakeSetupStore();
    private final TradePlans plans = new TradePlans(store, setups, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID ada = UUID.randomUUID();
    private UUID breakout;
    private UUID tradeId;

    @BeforeEach
    void setUp() {
        breakout = setup(ada, true);
        var terms = new TradeTerms(
                UUID.randomUUID(),
                UUID.randomUUID(),
                breakout,
                Direction.LONG,
                null,
                new PlannedLevels(new BigDecimal("2000"), new BigDecimal("1990"), null, BigDecimal.ONE),
                null,
                null,
                List.of());
        var trade = Trade.plan(UUID.randomUUID(), ada, terms, NOW);
        trades.insert(trade, "test");
        tradeId = trade.id();
    }

    private UUID setup(UUID owner, boolean active) {
        var setup = new Setup(
                UUID.randomUUID(),
                owner,
                SetupDetails.of("Setup " + UUID.randomUUID(), null, List.of("H1"), List.of(), List.of()),
                active,
                NOW,
                NOW,
                0);
        setups.insert(setup, "test");
        return setup.id();
    }

    private static PlanCommand command(String thesis, Integer confidence) {
        return new PlanCommand(
                thesis,
                List.of("Session open", "session open"),
                "Uptrend on H4",
                "Entry at the retest",
                "Close below 1990",
                confidence,
                List.of("CALM", "FOCUSED"),
                2,
                List.of(new PlanCommand.Answer("rule:x:1", "Trend on H4", "YES")));
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void getTradePlan_noneWritten_answersEmptyFieldsWithTheTradesSetup() {
        var view = plans.getTradePlan(ada, tradeId);

        assertThat(view.setupId()).isEqualTo(breakout);
        assertThat(view.thesis()).isNull();
        assertThat(view.confluences()).isEmpty();
        assertThat(view.checklist()).isEmpty();
        assertThat(view.complete()).isFalse();
    }

    @Test
    void saveTradePlan_sameSetup_storesThePlanAndAnswersItComplete() {
        var view = plans.saveTradePlan(ada, tradeId, breakout, command("Sweep then break", 4));

        assertThat(view.complete()).isTrue();
        assertThat(view.confluences()).containsExactly("Session open");
        assertThat(view.emotionsBefore()).containsExactly(Emotion.CALM, Emotion.FOCUSED);
        assertThat(view.checklist()).singleElement().satisfies(item -> {
            assertThat(item.itemKey()).isEqualTo("rule:x:1");
            assertThat(item.answer()).isEqualTo("YES");
        });
        assertThat(store.changedSetups).isEmpty();
        assertThat(plans.getTradePlan(ada, tradeId)).isEqualTo(view);
    }

    @Test
    void saveTradePlan_secondTime_replacesThePlanAndKeepsItsCreationTime() {
        plans.saveTradePlan(ada, tradeId, breakout, command("First", 4));
        var created = store.rows.get(tradeId).createdAt();

        var view = plans.saveTradePlan(ada, tradeId, breakout, command("Second", null));

        assertThat(view.thesis()).isEqualTo("Second");
        assertThat(view.complete()).isFalse();
        assertThat(store.rows.get(tradeId).createdAt()).isEqualTo(created);
    }

    @Test
    void saveTradePlan_otherOrNoSetup_changesTheTradesSetup() {
        var range = setup(ada, true);

        assertThat(plans.saveTradePlan(ada, tradeId, range, command("A", 3)).setupId())
                .isEqualTo(range);
        assertThat(store.changedSetups).containsEntry(tradeId, Optional.of(range));

        assertThat(plans.saveTradePlan(ada, tradeId, null, command("A", 3)).setupId())
                .isNull();
        assertThat(plans.getTradePlan(ada, tradeId).setupId()).isNull();
    }

    @Test
    void saveTradePlan_retiredSetupNewlyChosen_isSetupRetired_butTheOneAlreadyOnTheTradeStays() {
        var retired = setup(ada, false);

        assertCode(() -> plans.saveTradePlan(ada, tradeId, retired, command("A", 3)), TradeErrorCode.SETUP_RETIRED);
        setups.findOwned(ada, breakout)
                .orElseThrow()
                .edit(setups.findOwned(ada, breakout).orElseThrow().details(), false, NOW);

        assertThat(plans.saveTradePlan(ada, tradeId, breakout, command("A", 3)).setupId())
                .isEqualTo(breakout);
        assertThat(store.rows).containsKey(tradeId);
    }

    @Test
    void saveTradePlan_anotherMembersSetup_isSetupNotFoundAndStoresNothing() {
        var bobs = setup(UUID.randomUUID(), true);

        assertCode(() -> plans.saveTradePlan(ada, tradeId, bobs, command("A", 3)), SetupErrorCode.SETUP_NOT_FOUND);
        assertThat(store.rows).isEmpty();
    }

    @Test
    void anotherMembersTrade_isTradeNotFound() {
        var bob = UUID.randomUUID();

        assertCode(() -> plans.getTradePlan(bob, tradeId), TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> plans.saveTradePlan(bob, tradeId, null, command("A", 3)), TradeErrorCode.TRADE_NOT_FOUND);
        assertCode(() -> plans.getTradePlan(ada, UUID.randomUUID()), TradeErrorCode.TRADE_NOT_FOUND);
    }

    @Test
    void saveTradePlan_brokenRule_isValidationFailed() {
        assertCode(
                () -> plans.saveTradePlan(ada, tradeId, breakout, command("A", 9)), CommonErrorCode.VALIDATION_FAILED);
        var badAnswer = new PlanCommand(
                null, null, null, null, null, null, null, null, List.of(new PlanCommand.Answer("k", "t", "MAYBE")));
        assertCode(() -> plans.saveTradePlan(ada, tradeId, breakout, badAnswer), CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.rows).isEmpty();
    }

    @Test
    void exportAndErasure_holdAndDeleteTheOwnersPlansOnly() {
        plans.saveTradePlan(ada, tradeId, breakout, command("Mine", 4));

        assertThat(new TradePlanExport(store).plansOf(ada)).singleElement().satisfies(plan -> {
            assertThat(plan.tradeId()).isEqualTo(tradeId);
            assertThat(plan.thesis()).isEqualTo("Mine");
            assertThat(plan.checklist()).hasSize(1);
            assertThat(plan.createdAt()).isEqualTo(NOW);
        });
        assertThat(new TradePlanExport(store).plansOf(UUID.randomUUID())).isEmpty();
        assertThat(new TradePlanErasure(store).eraseOf(UUID.randomUUID())).isZero();
        assertThat(new TradePlanErasure(store).eraseOf(ada)).isEqualTo(1);
        assertThat(new TradePlanErasure(store).eraseOf(ada)).isZero();
    }
}
