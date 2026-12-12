package com.edgefromzero.journal.account.application;

import com.edgefromzero.journal.account.domain.AccountKind;
import com.edgefromzero.journal.account.domain.Platform;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.money.domain.Decimals;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Trading account as its owner sees it. {@code startingBalance} is a decimal string in the account's currency;
 * {@code loginLinked} tells whether an Import stored the report's login hash (never the number); {@code version} is sent
 * back with an edit.
 */
public record TradingAccountView(
        UUID id,
        String name,
        @Nullable String broker,
        Platform platform,
        AccountKind kind,
        String currency,
        int serverUtcOffsetMinutes,
        String startingBalance,
        boolean archived,
        boolean loginLinked,
        long version) {

    public static TradingAccountView of(TradingAccount account, long version) {
        var details = account.details();
        return new TradingAccountView(
                account.id(),
                details.name(),
                details.broker(),
                details.platform(),
                details.kind(),
                details.currency(),
                details.serverUtcOffsetMinutes(),
                Decimals.format(details.startingBalance()),
                account.archived(),
                account.loginLinked(),
                version);
    }

    public static TradingAccountView of(TradingAccount account) {
        return of(account, account.version());
    }
}
