package com.edgefromzero.journal.instrument.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** JRN-01 rules of Instruments without Spring or a database; the store is a fake with the database's rules. */
class ManageInstrumentsTest {

    private static final Instant NOW = Instant.parse("2026-12-13T08:00:00Z");

    private FakeInstrumentStore store;
    private ManageInstruments instruments;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        store = new FakeInstrumentStore();
        instruments = new ManageInstruments(store, new InstrumentDefaults(store), Clock.fixed(NOW, ZoneOffset.UTC));
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    private static InstrumentCommand command(String symbol) {
        return new InstrumentCommand(symbol, "1", "0.1", "0.1", 1, "EUR");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void listMyInstruments_firstRead_seedsTheSevenDefaultsBySymbolOnce() {
        var first = instruments.listMyInstruments(ada, 0, 100);
        var second = instruments.listMyInstruments(ada, 0, 3);

        assertThat(first.items())
                .extracting(InstrumentView::symbol)
                .containsExactly("BTCUSD", "EURUSD", "GBPUSD", "NAS100", "US30", "USDJPY", "XAUUSD");
        assertThat(first.total()).isEqualTo(7);
        assertThat(second.items()).hasSize(3);
        assertThat(second.total()).isEqualTo(7);
        var gold = first.items().get(6);
        assertThat(gold.contractSize()).isEqualTo("100");
        assertThat(gold.tickSize()).isEqualTo("0.01");
        assertThat(gold.tickValue()).isEqualTo("1");
        assertThat(gold.digits()).isEqualTo(2);
        assertThat(gold.quoteCurrency()).isEqualTo("USD");
        assertThat(store.of(bob)).isEmpty();
    }

    @Test
    void listMyInstruments_afterDeletingADefault_doesNotCopyItAgain() {
        var listed = instruments.listMyInstruments(ada, 0, 100);
        instruments.deleteInstrument(ada, listed.items().get(0).id());

        assertThat(instruments.listMyInstruments(ada, 0, 100).total()).isEqualTo(6);
    }

    @Test
    void listMyInstruments_badPaging_isValidationFailed() {
        assertCode(() -> instruments.listMyInstruments(ada, -1, 10), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> instruments.listMyInstruments(ada, 0, 101), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void seedIfNone_memberWithAnOwnInstrument_copiesNothing() {
        instruments.createInstrument(ada, command("GER40"));

        assertThat(new InstrumentDefaults(store).seedIfNone(ada, NOW)).isZero();
        assertThat(instruments.listMyInstruments(ada, 0, 100).total()).isEqualTo(1);
    }

    @Test
    void createInstrument_valid_isStored_takenSymbolAnyCaseIsConflict() {
        var view = instruments.createInstrument(ada, command("GER40"));

        assertThat(view.symbol()).isEqualTo("GER40");
        assertThat(view.tickValue()).isEqualTo("0.1");
        assertThat(view.version()).isZero();
        assertCode(
                () -> instruments.createInstrument(ada, command("ger40")), InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN);
        assertThat(instruments.createInstrument(bob, command("ger40")).symbol()).isEqualTo("ger40");
        store.loseNextSymbolRace = true;
        assertCode(
                () -> instruments.createInstrument(ada, command("UK100")), InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN);
    }

    @Test
    void createInstrument_brokenField_isValidationFailed() {
        assertCode(
                () -> instruments.createInstrument(ada, new InstrumentCommand("A", "0", "1", "1", 2, "USD")),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void updateInstrument_currentVersion_replacesTheSpecAndRaisesTheVersion() {
        var created = instruments.createInstrument(ada, command("GER40"));

        var updated = instruments.updateInstrument(
                ada, created.id(), 0, new InstrumentCommand("DE40", "25", "0.5", "12.5", 1, "EUR"));

        assertThat(updated.symbol()).isEqualTo("DE40");
        assertThat(updated.contractSize()).isEqualTo("25");
        assertThat(updated.version()).isEqualTo(1);
        assertCode(() -> instruments.updateInstrument(ada, created.id(), 0, command("DE40")), CommonErrorCode.CONFLICT);
    }

    @Test
    void updateInstrument_otherMembersUnknownTakenOrBroken_areRefused() {
        var ger = instruments.createInstrument(ada, command("GER40"));
        instruments.createInstrument(ada, command("UK100"));

        assertCode(
                () -> instruments.updateInstrument(bob, ger.id(), 0, command("X")),
                InstrumentErrorCode.INSTRUMENT_NOT_FOUND);
        assertCode(
                () -> instruments.updateInstrument(ada, UUID.randomUUID(), 0, command("X")),
                InstrumentErrorCode.INSTRUMENT_NOT_FOUND);
        assertCode(
                () -> instruments.updateInstrument(ada, ger.id(), 0, command("uk100")),
                InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN);
        assertCode(
                () -> instruments.updateInstrument(
                        ada, ger.id(), 0, new InstrumentCommand("GER40", "1", "1", "1", 9, "EUR")),
                CommonErrorCode.VALIDATION_FAILED);
        store.loseNextSymbolRace = true;
        assertCode(
                () -> instruments.updateInstrument(ada, ger.id(), 0, command("FRA40")),
                InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN);
        assertThat(instruments
                        .updateInstrument(ada, ger.id(), 0, command("ger40"))
                        .symbol())
                .isEqualTo("ger40");
    }

    @Test
    void deleteInstrument_unused_isGone_inUseIsInstrumentInUse_otherMembersIsNotFound() {
        var unused = instruments.createInstrument(ada, command("GER40"));
        var used = instruments.createInstrument(ada, command("UK100"));
        store.markInUse(used.id());

        instruments.deleteInstrument(ada, unused.id());

        assertThat(store.find(ada, unused.id())).isEmpty();
        assertCode(() -> instruments.deleteInstrument(ada, used.id()), InstrumentErrorCode.INSTRUMENT_IN_USE);
        assertCode(() -> instruments.deleteInstrument(bob, used.id()), InstrumentErrorCode.INSTRUMENT_NOT_FOUND);
    }

    @Test
    void exportAndErasure_readAndDeleteTheOwnersRowsOnly() {
        instruments.listMyInstruments(ada, 0, 10);
        instruments.createInstrument(ada, command("GER40"));
        instruments.createInstrument(bob, command("GER40"));

        var exported = new InstrumentExport(store).instrumentsOf(ada);
        var erased = new InstrumentErasure(store).eraseOf(ada);

        assertThat(exported).hasSize(8);
        assertThat(exported).filteredOn(ExportedInstrument::fromDefaults).hasSize(7);
        assertThat(exported)
                .filteredOn(i -> i.symbol().equals("GER40"))
                .singleElement()
                .satisfies(i -> assertThat(i.fromDefaults()).isFalse());
        assertThat(erased).isEqualTo(8);
        assertThat(store.of(ada)).isEmpty();
        assertThat(store.of(bob)).hasSize(1);
    }
}
