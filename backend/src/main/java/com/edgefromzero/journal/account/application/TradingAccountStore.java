package com.edgefromzero.journal.account.application;

import com.edgefromzero.journal.account.domain.TradingAccount;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code journal.trading_accounts}; every method reads or writes the rows of {@code userId} only. */
public interface TradingAccountStore {

    /** The owner's accounts of the filter by name (case ignored), one page. */
    List<TradingAccount> page(UUID userId, ArchivedFilter filter, int page, int size);

    long count(UUID userId, ArchivedFilter filter);

    Optional<TradingAccount> find(UUID userId, UUID id);

    /** True when an account of the owner other than {@code except} (null for none) has {@code name}, case ignored. */
    boolean nameTaken(UUID userId, String name, @Nullable UUID except);

    /** Throws {@link AccountNameTakenException} when {@code trading_accounts_user_name_uq} refuses the name. */
    void insert(TradingAccount account, String actor);

    /**
     * Writes the fields when the stored version is {@code expectedVersion} and raises it by one; false when the row is gone
     * or its version moved. Throws {@link AccountNameTakenException} as {@link #insert} does.
     */
    boolean update(TradingAccount account, long expectedVersion, String actor);

    /** False when the owner has no such account; throws {@link AccountInUseException} when a Trade still uses it. */
    boolean delete(UUID userId, UUID id);

    /** Every account of the owner by name, for the data export (no login hash). */
    List<ExportedTradingAccount> allOf(UUID userId);

    /** Deletes every account of the owner (the account deletion); the number of rows deleted. */
    int deleteOfUser(UUID userId);
}
