package com.edgefromzero.journal.account.infrastructure;

import com.edgefromzero.journal.account.application.AccountInUseException;
import com.edgefromzero.journal.account.application.AccountNameTakenException;
import com.edgefromzero.journal.account.application.ArchivedFilter;
import com.edgefromzero.journal.account.application.ExportedTradingAccount;
import com.edgefromzero.journal.account.application.TradingAccountStore;
import com.edgefromzero.journal.account.domain.AccountDetails;
import com.edgefromzero.journal.account.domain.AccountKind;
import com.edgefromzero.journal.account.domain.Platform;
import com.edgefromzero.journal.account.domain.TradingAccount;
import com.edgefromzero.journal.money.domain.Decimals;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTradingAccountStore implements TradingAccountStore {

    static final String NAME_CONSTRAINT = "trading_accounts_user_name_uq";

    /**
     * The foreign keys of other journal tables that refuse the delete of an account in use (decision 34); JRN-02 creates
     * {@code trades_account_fk}.
     */
    static final List<String> IN_USE_CONSTRAINTS = List.of("trades_account_fk");

    private static final String COLUMNS =
            "id, user_id, name, broker, platform, kind, currency, server_utc_offset_minutes,"
                    + " starting_balance, archived, login_number_hash IS NOT NULL AS login_linked, created_at, updated_at, version";

    private final JdbcTemplate jdbc;

    JdbcTradingAccountStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TradingAccount> page(UUID userId, ArchivedFilter filter, int page, int size) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.trading_accounts WHERE user_id = ?" + archived(filter)
                        + " ORDER BY lower(name), id LIMIT ? OFFSET ?",
                (rs, row) -> account(rs),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId, ArchivedFilter filter) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.trading_accounts WHERE user_id = ?" + archived(filter),
                Long.class,
                userId);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<TradingAccount> find(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.trading_accounts WHERE user_id = ? AND id = ?",
                        (rs, row) -> account(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID except) {
        if (except == null) {
            return Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM journal.trading_accounts WHERE user_id = ? AND lower(name) = lower(?))",
                    Boolean.class,
                    userId,
                    name));
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.trading_accounts WHERE user_id = ? AND lower(name) = lower(?)"
                        + " AND id <> ?)",
                Boolean.class,
                userId,
                name,
                except));
    }

    @Override
    public void insert(TradingAccount account, String actor) {
        var details = account.details();
        try {
            jdbc.update(
                    "INSERT INTO journal.trading_accounts (id, created_at, updated_at, created_by, updated_by, version,"
                            + " user_id, name, broker, platform, kind, currency, server_utc_offset_minutes,"
                            + " starting_balance, archived) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    account.id(),
                    Timestamp.from(account.createdAt()),
                    Timestamp.from(account.updatedAt()),
                    actor,
                    actor,
                    account.userId(),
                    details.name(),
                    details.broker(),
                    details.platform().name(),
                    details.kind().name(),
                    details.currency(),
                    details.serverUtcOffsetMinutes(),
                    details.startingBalance(),
                    account.archived());
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public boolean update(TradingAccount account, long expectedVersion, String actor) {
        var details = account.details();
        try {
            return jdbc.update(
                            "UPDATE journal.trading_accounts SET name = ?, broker = ?, platform = ?, kind = ?, currency = ?,"
                                    + " server_utc_offset_minutes = ?, starting_balance = ?, archived = ?,"
                                    + " updated_at = ?, updated_by = ?, version = version + 1"
                                    + " WHERE user_id = ? AND id = ? AND version = ?",
                            details.name(),
                            details.broker(),
                            details.platform().name(),
                            details.kind().name(),
                            details.currency(),
                            details.serverUtcOffsetMinutes(),
                            details.startingBalance(),
                            account.archived(),
                            Timestamp.from(account.updatedAt()),
                            actor,
                            account.userId(),
                            account.id(),
                            expectedVersion)
                    == 1;
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        try {
            return jdbc.update("DELETE FROM journal.trading_accounts WHERE user_id = ? AND id = ?", userId, id) == 1;
        } catch (DataIntegrityViolationException violation) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(violation).getMessage());
            if (IN_USE_CONSTRAINTS.stream().anyMatch(message::contains)) {
                throw new AccountInUseException(violation);
            }
            throw violation;
        }
    }

    @Override
    public List<ExportedTradingAccount> allOf(UUID userId) {
        return jdbc.query(
                "SELECT id, name, broker, platform, kind, currency, server_utc_offset_minutes, starting_balance, archived,"
                        + " created_at FROM journal.trading_accounts WHERE user_id = ? ORDER BY lower(name), id",
                (rs, row) -> new ExportedTradingAccount(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("broker"),
                        rs.getString("platform"),
                        rs.getString("kind"),
                        rs.getString("currency"),
                        rs.getInt("server_utc_offset_minutes"),
                        Decimals.format(rs.getBigDecimal("starting_balance")),
                        rs.getBoolean("archived"),
                        rs.getTimestamp("created_at").toInstant()),
                userId);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM journal.trading_accounts WHERE user_id = ?", userId);
    }

    private static String archived(ArchivedFilter filter) {
        return switch (filter) {
            case ACTIVE -> " AND NOT archived";
            case ARCHIVED -> " AND archived";
            case ALL -> "";
        };
    }

    private static RuntimeException translated(DuplicateKeyException duplicate) {
        var message = String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
        if (message.contains(NAME_CONSTRAINT)) {
            return new AccountNameTakenException(duplicate);
        }
        return duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }

    private static TradingAccount account(ResultSet rs) throws SQLException {
        var details = new AccountDetails(
                rs.getString("name"),
                rs.getString("broker"),
                Platform.valueOf(rs.getString("platform")),
                AccountKind.valueOf(rs.getString("kind")),
                rs.getString("currency"),
                rs.getInt("server_utc_offset_minutes"),
                rs.getBigDecimal("starting_balance"));
        return new TradingAccount(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                details,
                rs.getBoolean("archived"),
                rs.getBoolean("login_linked"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }
}
