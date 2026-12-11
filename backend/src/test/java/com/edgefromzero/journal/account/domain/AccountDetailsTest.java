package com.edgefromzero.journal.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccountDetailsTest {

    private static AccountDetails valid(String name, String broker, Integer offset, String balance) {
        return AccountDetails.of(name, broker, "MT5", "DEMO", "USD", offset, balance);
    }

    @Test
    void of_validFields_areTrimmedAndKept() {
        var details = AccountDetails.of("  Main demo  ", "  IC Markets ", "OTHER", "LIVE", "EUR", -345, "2500.5");

        assertThat(details.name()).isEqualTo("Main demo");
        assertThat(details.broker()).isEqualTo("IC Markets");
        assertThat(details.platform()).isEqualTo(Platform.OTHER);
        assertThat(details.kind()).isEqualTo(AccountKind.LIVE);
        assertThat(details.currency()).isEqualTo("EUR");
        assertThat(details.serverUtcOffsetMinutes()).isEqualTo(-345);
        assertThat(details.startingBalance()).isEqualByComparingTo(new BigDecimal("2500.5"));
    }

    @Test
    void of_blankOrMissingBroker_isNone() {
        assertThat(valid("A", "   ", 0, "0").broker()).isNull();
        assertThat(valid("A", null, 0, "0").broker()).isNull();
    }

    @Test
    void of_limits_areAccepted() {
        assertThat(valid("x".repeat(50), "b".repeat(50), -720, "0").name()).hasSize(50);
        assertThat(valid("x", null, 840, "999999999999999.9999").serverUtcOffsetMinutes())
                .isEqualTo(840);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void of_blankName_isRefused(String name) {
        assertThatThrownBy(() -> valid(name, null, 0, "0"))
                .isInstanceOf(AccountRejectedException.class)
                .hasMessage("name must be 1 to 50 characters.");
    }

    @Test
    void of_brokenFields_areRefusedOneByOne() {
        assertThatThrownBy(() -> valid(null, null, 0, "0")).hasMessageContaining("name");
        assertThatThrownBy(() -> valid("x".repeat(51), null, 0, "0")).hasMessageContaining("name");
        assertThatThrownBy(() -> valid("a\tb", null, 0, "0")).hasMessage("name must be plain text.");
        assertThatThrownBy(() -> valid("A", "b".repeat(51), 0, "0")).hasMessageContaining("broker");
        assertThatThrownBy(() -> valid("A", "a\u0007b", 0, "0")).hasMessage("broker must be plain text.");
        assertThatThrownBy(() -> AccountDetails.of("A", null, "MT4", "DEMO", "USD", 0, "0"))
                .hasMessageContaining("platform");
        assertThatThrownBy(() -> AccountDetails.of("A", null, null, "DEMO", "USD", 0, "0"))
                .hasMessageContaining("platform");
        assertThatThrownBy(() -> AccountDetails.of("A", null, "MT5", "demo", "USD", 0, "0"))
                .hasMessageContaining("kind");
        assertThatThrownBy(() -> AccountDetails.of("A", null, "MT5", "DEMO", "usd", 0, "0"))
                .hasMessageContaining("currency");
        assertThatThrownBy(() -> AccountDetails.of("A", null, "MT5", "DEMO", "USDT", 0, "0"))
                .hasMessageContaining("currency");
        assertThatThrownBy(() -> AccountDetails.of("A", null, "MT5", "DEMO", null, 0, "0"))
                .hasMessageContaining("currency");
    }

    @ParameterizedTest
    @ValueSource(ints = {-735, 855, 10, -1})
    void of_offsetOutOfRangeOrOffStep_isRefused(int offset) {
        assertThatThrownBy(() -> valid("A", null, offset, "0"))
                .hasMessage("serverUtcOffsetMinutes must be -720 to 840 in steps of 15.");
    }

    @Test
    void of_missingOffset_isRefused() {
        assertThatThrownBy(() -> valid("A", null, null, "0")).hasMessageContaining("serverUtcOffsetMinutes");
    }

    @Test
    void of_negativeOrTooPreciseBalance_isRefused() {
        assertThatThrownBy(() -> valid("A", null, 0, "-1")).hasMessage("startingBalance must be 0 or more.");
        assertThatThrownBy(() -> valid("A", null, 0, "1.00001"))
                .hasMessage("startingBalance may have at most 4 decimals.");
        assertThatThrownBy(() -> valid("A", null, 0, "1e3")).hasMessageContaining("startingBalance must be a decimal");
    }

    @Test
    void tradingAccount_createAndChange_keepIdOwnerAndCreationTime() {
        var created = Instant.parse("2026-12-13T08:00:00Z");
        var owner = UUID.randomUUID();
        var account = TradingAccount.create(UUID.randomUUID(), owner, valid("A", null, 0, "0"), created);

        account.change(valid("B", null, 60, "10"), true, created.plusSeconds(60));

        assertThat(account.userId()).isEqualTo(owner);
        assertThat(account.details().name()).isEqualTo("B");
        assertThat(account.archived()).isTrue();
        assertThat(account.loginLinked()).isFalse();
        assertThat(account.createdAt()).isEqualTo(created);
        assertThat(account.updatedAt()).isEqualTo(created.plusSeconds(60));
        assertThat(account.version()).isZero();
    }
}
