package com.edgefromzero.journal.account.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.account.domain.AccountDetails;
import com.edgefromzero.journal.account.domain.AccountRejectedException;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.instrument.application.InstrumentDefaults;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-01: a Member keeps their Trading accounts. Every method needs {@code JOURNAL_USE} and reads or writes only the
 * caller's rows ({@code user_id = member}): another member's account answers {@code 404 TRADING_ACCOUNT_NOT_FOUND}, an
 * Administrator's token included (ADR 0024). Not audited, no event (Phase 3 plan, decision 30).
 */
@Service
public class ManageTradingAccounts {

    public static final int MAX_SIZE = 100;

    private final TradingAccountStore accounts;
    private final InstrumentDefaults instrumentDefaults;
    private final Clock clock;

    public ManageTradingAccounts(TradingAccountStore accounts, InstrumentDefaults instrumentDefaults, Clock clock) {
        this.accounts = accounts;
        this.instrumentDefaults = instrumentDefaults;
        this.clock = clock;
    }

    /** The caller's accounts by name; {@code archived} is {@code false} (default), {@code true} or {@code all}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradingAccountPage listMyTradingAccounts(UUID member, String archived, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        ArchivedFilter filter;
        try {
            filter = ArchivedFilter.of(archived);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }
        var items = accounts.page(member, filter, page, size).stream()
                .map(TradingAccountView::of)
                .toList();
        return new TradingAccountPage(items, page, size, accounts.count(member, filter));
    }

    /**
     * A new account of the caller. A name another of their accounts has (case ignored) is {@code 409 ACCOUNT_NAME_TAKEN};
     * the first account also copies the default Instruments into the caller's list (decision 6).
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradingAccountView createTradingAccount(UUID member, AccountCommand command) {
        var details = details(command);
        if (accounts.nameTaken(member, details.name(), null)) {
            throw nameTaken();
        }
        var now = clock.instant();
        instrumentDefaults.seedIfNone(member, now);
        var account = TradingAccount.create(Ids.newId(), member, details, now);
        try {
            accounts.insert(account, member.toString());
        } catch (AccountNameTakenException taken) {
            throw nameTaken();
        }
        return TradingAccountView.of(account);
    }

    /**
     * Replaces the fields and the archived flag when {@code version} is the stored one (else {@code 409 CONFLICT}); an
     * archived account is hidden from the pickers and stays in the lists of {@code archived=true} and {@code all}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradingAccountView updateTradingAccount(
            UUID member, UUID id, long version, AccountCommand command, boolean archived) {
        var details = details(command);
        var account = accounts.find(member, id).orElseThrow(ManageTradingAccounts::notFound);
        if (account.version() != version) {
            throw versionConflict();
        }
        if (accounts.nameTaken(member, details.name(), id)) {
            throw nameTaken();
        }
        account.change(details, archived, clock.instant());
        try {
            if (!accounts.update(account, version, member.toString())) {
                throw versionConflict();
            }
        } catch (AccountNameTakenException taken) {
            throw nameTaken();
        }
        return TradingAccountView.of(account, version + 1);
    }

    /** Deletes an account no Trade uses; one in use is {@code 409 ACCOUNT_IN_USE} (archive it instead, decision 34). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public void deleteTradingAccount(UUID member, UUID id) {
        boolean deleted;
        try {
            deleted = accounts.delete(member, id);
        } catch (AccountInUseException inUse) {
            throw new BusinessException(
                    AccountErrorCode.ACCOUNT_IN_USE,
                    "Trades use this account, so it cannot be deleted; archive it instead.");
        }
        if (!deleted) {
            throw notFound();
        }
    }

    private static AccountDetails details(AccountCommand command) {
        try {
            return AccountDetails.of(
                    command.name(),
                    command.broker(),
                    command.platform(),
                    command.kind(),
                    command.currency(),
                    command.serverUtcOffsetMinutes(),
                    command.startingBalance());
        } catch (AccountRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    private static BusinessException notFound() {
        return new BusinessException(AccountErrorCode.TRADING_ACCOUNT_NOT_FOUND, "Trading account not found.");
    }

    private static BusinessException nameTaken() {
        return new BusinessException(AccountErrorCode.ACCOUNT_NAME_TAKEN, "Another of your accounts has this name.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The account changed since you opened it; reload it and edit again.");
    }
}
