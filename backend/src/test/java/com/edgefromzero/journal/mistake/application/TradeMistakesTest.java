package com.edgefromzero.journal.mistake.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.mistake.FakeMistakeStore;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class TradeMistakesTest {

    private final FakeMistakeStore store = new FakeMistakeStore();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T09:00:00Z"), ZoneOffset.UTC);
    private final MyMistakes mistakes = new MyMistakes(store, new MistakeDefaults(store), clock);
    private final TradeMistakes tradeMistakes = new TradeMistakes(store, store, clock);
    private final UUID ada = UUID.randomUUID();
    private final UUID trade = UUID.randomUUID();

    private static void fails(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(code));
    }

    private UUID mistake(String group, String name) {
        return mistakes.createMistake(ada, group, name).id();
    }

    @Test
    void replace_setsTheTradesMistakes_byGroupThenName_withCosts() {
        store.addTrade(ada, trade);
        var fomo = mistake("PSYCHOLOGY", "FOMO entry");
        var late = mistake("EXECUTION", "Late entry");

        var views = tradeMistakes.replace(
                ada, trade, List.of(new TradeMistakeItem(fomo, "1.2500"), new TradeMistakeItem(late, null)));

        assertThat(views).extracting(TradeMistakeView::mistakeId).containsExactly(late, fomo);
        assertThat(views).extracting(TradeMistakeView::costR).containsExactly(null, "1.25");
        assertThat(tradeMistakes.listTradeMistakes(ada, trade)).isEqualTo(views);
    }

    @Test
    void replace_emptyList_removesEveryMistake() {
        store.addTrade(ada, trade);
        tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(mistake("RISK", "Oversized"), "1")));

        assertThat(tradeMistakes.replace(ada, trade, List.of())).isEmpty();
    }

    @Test
    void replace_retiredMistake_staysWhenTheTradeHasIt_butCannotBeAddedAnew() {
        store.addTrade(ada, trade);
        var other = UUID.randomUUID();
        store.addTrade(ada, other);
        var old = mistake("PLAN", "Old habit");
        tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(old, "1")));
        mistakes.updateMistake(ada, old, "PLAN", "Old habit", true);

        var kept = tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(old, "2")));

        assertThat(kept).singleElement().satisfies(v -> {
            assertThat(v.retired()).isTrue();
            assertThat(v.costR()).isEqualTo("2");
        });
        fails(
                () -> tradeMistakes.replace(ada, other, List.of(new TradeMistakeItem(old, null))),
                MistakeErrorCode.MISTAKE_RETIRED);
    }

    @Test
    void replace_anotherMembersTradeOrMistake_isNotFound() {
        store.addTrade(ada, trade);
        var bob = UUID.randomUUID();
        var bobs = mistakes.createMistake(bob, "PLAN", "Bob's own").id();

        fails(() -> tradeMistakes.replace(bob, trade, List.of()), TradeErrorCode.TRADE_NOT_FOUND);
        fails(() -> tradeMistakes.listTradeMistakes(bob, trade), TradeErrorCode.TRADE_NOT_FOUND);
        fails(
                () -> tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(bobs, null))),
                MistakeErrorCode.MISTAKE_NOT_FOUND);
    }

    @Test
    void replace_invalidItems_areValidationErrors() {
        store.addTrade(ada, trade);
        var id = mistake("PLAN", "No plan");
        var tooMany = new ArrayList<TradeMistakeItem>();
        for (var i = 0; i < 21; i++) {
            tooMany.add(new TradeMistakeItem(UUID.randomUUID(), null));
        }

        fails(() -> tradeMistakes.replace(ada, trade, tooMany), CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> tradeMistakes.replace(
                        ada, trade, List.of(new TradeMistakeItem(id, "1"), new TradeMistakeItem(id, "2"))),
                CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(id, "101"))),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void exportAndErasure_holdAndDeleteTheOwnersRowsOnly() {
        store.addTrade(ada, trade);
        var id = mistake("RISK", "Oversized");
        tradeMistakes.replace(ada, trade, List.of(new TradeMistakeItem(id, "0.5")));
        mistakes.createMistake(UUID.randomUUID(), "RISK", "Other's");

        var exported = new MistakeExport(store).mistakesOf(ada);

        assertThat(exported).singleElement().satisfies(m -> {
            assertThat(m.name()).isEqualTo("Oversized");
            assertThat(m.fromDefaults()).isFalse();
            assertThat(m.trades()).containsExactly(new ExportedMistake.OnTrade(trade, "0.5"));
        });
        assertThat(new MistakeErasure(store).eraseOf(ada)).isEqualTo(1);
        assertThat(new MistakeExport(store).mistakesOf(ada)).isEmpty();
    }
}
