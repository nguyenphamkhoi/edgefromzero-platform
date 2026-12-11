package com.edgefromzero.journal.account;

import com.edgefromzero.journal.account.application.AccountInUseException;
import com.edgefromzero.journal.account.application.AccountNameTakenException;
import com.edgefromzero.journal.account.application.ArchivedFilter;
import com.edgefromzero.journal.account.application.ExportedTradingAccount;
import com.edgefromzero.journal.account.application.TradingAccountStore;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.money.domain.Decimals;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link TradingAccountStore} with the database's rules: the owner filter, the name and version checks. */
public class FakeTradingAccountStore implements TradingAccountStore {

    private final Map<UUID, TradingAccount> rows = new LinkedHashMap<>();
    private final Set<UUID> inUse = new HashSet<>();
    public boolean loseNextNameRace;

    /** A stored row as the database would hold it, with its version. */
    public void put(TradingAccount account) {
        rows.put(account.id(), account);
    }

    public void markInUse(UUID id) {
        inUse.add(id);
    }

    public Optional<TradingAccount> row(UUID id) {
        return Optional.ofNullable(rows.get(id));
    }

    @Override
    public List<TradingAccount> page(UUID userId, ArchivedFilter filter, int page, int size) {
        return mine(userId, filter).stream()
                .skip((long) page * size)
                .limit(size)
                .toList();
    }

    @Override
    public long count(UUID userId, ArchivedFilter filter) {
        return mine(userId, filter).size();
    }

    @Override
    public Optional<TradingAccount> find(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(a -> a.userId().equals(userId));
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID except) {
        return rows.values().stream()
                .anyMatch(a -> a.userId().equals(userId)
                        && !a.id().equals(except)
                        && lower(a.details().name()).equals(lower(name)));
    }

    @Override
    public void insert(TradingAccount account, String actor) {
        if (loseNextNameRace) {
            loseNextNameRace = false;
            throw new AccountNameTakenException(null);
        }
        rows.put(account.id(), account);
    }

    @Override
    public boolean update(TradingAccount account, long expectedVersion, String actor) {
        var stored = rows.get(account.id());
        if (loseNextNameRace) {
            loseNextNameRace = false;
            throw new AccountNameTakenException(null);
        }
        if (stored == null
                || stored.version() != expectedVersion
                || !stored.userId().equals(account.userId())) {
            return false;
        }
        rows.put(
                account.id(),
                new TradingAccount(
                        account.id(),
                        account.userId(),
                        account.details(),
                        account.archived(),
                        account.loginLinked(),
                        account.createdAt(),
                        account.updatedAt(),
                        expectedVersion + 1));
        return true;
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        if (find(userId, id).isEmpty()) {
            return false;
        }
        if (inUse.contains(id)) {
            throw new AccountInUseException(null);
        }
        rows.remove(id);
        return true;
    }

    @Override
    public List<ExportedTradingAccount> allOf(UUID userId) {
        return mine(userId, ArchivedFilter.ALL).stream()
                .map(a -> new ExportedTradingAccount(
                        a.id(),
                        a.details().name(),
                        a.details().broker(),
                        a.details().platform().name(),
                        a.details().kind().name(),
                        a.details().currency(),
                        a.details().serverUtcOffsetMinutes(),
                        Decimals.format(a.details().startingBalance()),
                        a.archived(),
                        a.createdAt()))
                .toList();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var mine = mine(userId, ArchivedFilter.ALL);
        mine.forEach(a -> rows.remove(a.id()));
        return mine.size();
    }

    private List<TradingAccount> mine(UUID userId, ArchivedFilter filter) {
        var result = new ArrayList<TradingAccount>();
        for (var account : rows.values()) {
            if (account.userId().equals(userId)
                    && (filter == ArchivedFilter.ALL || account.archived() == (filter == ArchivedFilter.ARCHIVED))) {
                result.add(account);
            }
        }
        result.sort(Comparator.comparing((TradingAccount a) -> lower(a.details().name())));
        return result;
    }

    private static String lower(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}
