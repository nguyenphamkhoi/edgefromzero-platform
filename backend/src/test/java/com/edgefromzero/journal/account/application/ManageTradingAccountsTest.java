package com.edgefromzero.journal.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.journal.account.FakeTradingAccountStore;
import com.edgefromzero.journal.account.domain.AccountKind;
import com.edgefromzero.journal.account.domain.Platform;
import com.edgefromzero.journal.instrument.FakeInstrumentStore;
import com.edgefromzero.journal.instrument.application.InstrumentDefaults;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** JRN-01 rules of Trading accounts without Spring or a database; the stores are fakes with the database's rules. */
class ManageTradingAccountsTest {

    private static final Instant NOW = Instant.parse("2026-12-13T08:00:00Z");

    private FakeTradingAccountStore store;
    private FakeInstrumentStore instruments;
    private ManageTradingAccounts accounts;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        store = new FakeTradingAccountStore();
        instruments = new FakeInstrumentStore();
        accounts =
                new ManageTradingAccounts(store, new InstrumentDefaults(instruments), Clock.fixed(NOW, ZoneOffset.UTC));
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    private static AccountCommand command(String name) {
        return new AccountCommand(name, "IC Markets", "MT5", "DEMO", "USD", 120, "10000.00");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void createTradingAccount_valid_isStoredAndSeedsTheDefaultInstrumentsOnce() {
        var view = accounts.createTradingAccount(ada, command("  Main demo "));
        accounts.createTradingAccount(ada, command("Second"));

        assertThat(view.name()).isEqualTo("Main demo");
        assertThat(view.broker()).isEqualTo("IC Markets");
        assertThat(view.platform()).isEqualTo(Platform.MT5);
        assertThat(view.kind()).isEqualTo(AccountKind.DEMO);
        assertThat(view.startingBalance()).isEqualTo("10000");
        assertThat(view.archived()).isFalse();
        assertThat(view.loginLinked()).isFalse();
        assertThat(view.version()).isZero();
        assertThat(store.find(ada, view.id())).isPresent();
        assertThat(instruments.of(ada)).hasSize(7);
        assertThat(instruments.of(bob)).isEmpty();
    }

    @Test
    void createTradingAccount_brokenField_isValidationFailedAndStoresNothing() {
        assertCode(
                () -> accounts.createTradingAccount(ada, new AccountCommand("A", null, "MT5", "DEMO", "USD", 7, "0")),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.count(ada, ArchivedFilter.ALL)).isZero();
        assertThat(instruments.of(ada)).isEmpty();
    }

    @Test
    void createTradingAccount_nameTakenAnyCase_isAccountNameTaken_otherMembersNameIsFree() {
        accounts.createTradingAccount(ada, command("Main"));

        assertCode(() -> accounts.createTradingAccount(ada, command("MAIN")), AccountErrorCode.ACCOUNT_NAME_TAKEN);
        assertThat(accounts.createTradingAccount(bob, command("Main")).name()).isEqualTo("Main");
    }

    @Test
    void createTradingAccount_nameRaceLostAtTheConstraint_isAccountNameTaken() {
        store.loseNextNameRace = true;

        assertCode(() -> accounts.createTradingAccount(ada, command("Main")), AccountErrorCode.ACCOUNT_NAME_TAKEN);
    }

    @Test
    void listMyTradingAccounts_filtersByArchivedAndPagesByName() {
        var zulu = accounts.createTradingAccount(ada, command("Zulu"));
        accounts.createTradingAccount(ada, command("alpha"));
        accounts.createTradingAccount(ada, command("Bravo"));
        accounts.updateTradingAccount(ada, zulu.id(), 0, command("Zulu"), true);
        accounts.createTradingAccount(bob, command("Bob's"));

        var active = accounts.listMyTradingAccounts(ada, "false", 0, 1);
        var archived = accounts.listMyTradingAccounts(ada, "true", 0, 10);
        var all = accounts.listMyTradingAccounts(ada, "ALL", 0, 10);
        var byDefault = accounts.listMyTradingAccounts(ada, null, 1, 1);

        assertThat(active.items()).extracting(TradingAccountView::name).containsExactly("alpha");
        assertThat(active.total()).isEqualTo(2);
        assertThat(archived.items()).extracting(TradingAccountView::name).containsExactly("Zulu");
        assertThat(all.items()).extracting(TradingAccountView::name).containsExactly("alpha", "Bravo", "Zulu");
        assertThat(byDefault.items()).extracting(TradingAccountView::name).containsExactly("Bravo");
        assertThat(byDefault.page()).isEqualTo(1);
        assertThat(byDefault.size()).isEqualTo(1);
    }

    @Test
    void listMyTradingAccounts_badPagingOrFilter_isValidationFailed() {
        assertCode(() -> accounts.listMyTradingAccounts(ada, "false", -1, 10), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> accounts.listMyTradingAccounts(ada, "false", 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> accounts.listMyTradingAccounts(ada, "false", 0, 101), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> accounts.listMyTradingAccounts(ada, "maybe", 0, 10), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void updateTradingAccount_currentVersion_replacesTheFieldsAndRaisesTheVersion() {
        var created = accounts.createTradingAccount(ada, command("Main"));

        var updated = accounts.updateTradingAccount(
                ada, created.id(), 0, new AccountCommand("main", null, "OTHER", "LIVE", "EUR", -60, "5.25"), true);

        assertThat(updated.name()).isEqualTo("main");
        assertThat(updated.broker()).isNull();
        assertThat(updated.platform()).isEqualTo(Platform.OTHER);
        assertThat(updated.currency()).isEqualTo("EUR");
        assertThat(updated.serverUtcOffsetMinutes()).isEqualTo(-60);
        assertThat(updated.startingBalance()).isEqualTo("5.25");
        assertThat(updated.archived()).isTrue();
        assertThat(updated.version()).isEqualTo(1);
        assertThat(store.row(created.id()).orElseThrow().version()).isEqualTo(1);
    }

    @Test
    void updateTradingAccount_staleVersion_isConflict() {
        var created = accounts.createTradingAccount(ada, command("Main"));
        accounts.updateTradingAccount(ada, created.id(), 0, command("Main"), false);

        assertCode(
                () -> accounts.updateTradingAccount(ada, created.id(), 0, command("Other"), false),
                CommonErrorCode.CONFLICT);
    }

    @Test
    void updateTradingAccount_anotherMembersOrUnknownId_isNotFound() {
        var created = accounts.createTradingAccount(ada, command("Main"));

        assertCode(
                () -> accounts.updateTradingAccount(bob, created.id(), 0, command("Mine"), false),
                AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND);
        assertCode(
                () -> accounts.updateTradingAccount(ada, UUID.randomUUID(), 0, command("Mine"), false),
                AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND);
    }

    @Test
    void updateTradingAccount_nameOfAnotherAccount_isNameTaken_ownNameIsKept() {
        var main = accounts.createTradingAccount(ada, command("Main"));
        accounts.createTradingAccount(ada, command("Second"));

        assertCode(
                () -> accounts.updateTradingAccount(ada, main.id(), 0, command("second"), false),
                AccountErrorCode.ACCOUNT_NAME_TAKEN);
        assertThat(accounts.updateTradingAccount(ada, main.id(), 0, command("MAIN"), false)
                        .name())
                .isEqualTo("MAIN");
        store.loseNextNameRace = true;
        assertCode(
                () -> accounts.updateTradingAccount(ada, main.id(), 1, command("Third"), false),
                AccountErrorCode.ACCOUNT_NAME_TAKEN);
    }

    @Test
    void updateTradingAccount_brokenField_isValidationFailed() {
        var main = accounts.createTradingAccount(ada, command("Main"));

        assertCode(
                () -> accounts.updateTradingAccount(
                        ada, main.id(), 0, new AccountCommand("Main", null, "MT5", "DEMO", "USD", 0, "-5"), false),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void deleteTradingAccount_unused_isGone_inUseIsAccountInUse_otherMembersIsNotFound() {
        var unused = accounts.createTradingAccount(ada, command("Unused"));
        var used = accounts.createTradingAccount(ada, command("Used"));
        store.markInUse(used.id());

        accounts.deleteTradingAccount(ada, unused.id());

        assertThat(store.find(ada, unused.id())).isEmpty();
        assertCode(() -> accounts.deleteTradingAccount(ada, used.id()), AccountErrorCode.ACCOUNT_IN_USE);
        assertCode(() -> accounts.deleteTradingAccount(bob, used.id()), AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND);
        assertCode(() -> accounts.deleteTradingAccount(ada, unused.id()), AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND);
    }

    @Test
    void exportAndErasure_readAndDeleteTheOwnersRowsOnly() {
        accounts.createTradingAccount(ada, command("Main"));
        accounts.createTradingAccount(bob, command("Bob's"));

        var exported = new TradingAccountExport(store).accountsOf(ada);
        var erased = new TradingAccountErasure(store).eraseOf(ada);

        assertThat(exported).singleElement().satisfies(a -> {
            assertThat(a.name()).isEqualTo("Main");
            assertThat(a.startingBalance()).isEqualTo("10000");
            assertThat(a.platform()).isEqualTo("MT5");
        });
        assertThat(erased).isEqualTo(1);
        assertThat(store.count(ada, ArchivedFilter.ALL)).isZero();
        assertThat(store.count(bob, ArchivedFilter.ALL)).isEqualTo(1);
    }
}
