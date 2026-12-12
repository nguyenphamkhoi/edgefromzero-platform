package com.edgefromzero.journal.instrument.infrastructure;

import com.edgefromzero.journal.instrument.application.ExportedInstrument;
import com.edgefromzero.journal.instrument.application.InstrumentInUseException;
import com.edgefromzero.journal.instrument.application.InstrumentStore;
import com.edgefromzero.journal.instrument.application.InstrumentSymbolTakenException;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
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
class JdbcInstrumentStore implements InstrumentStore {

    static final String SYMBOL_CONSTRAINT = "instruments_user_symbol_uq";

    /**
     * The foreign keys of other journal tables that refuse the delete of an Instrument in use (decision 34); JRN-02
     * creates {@code trades_instrument_fk}.
     */
    static final List<String> IN_USE_CONSTRAINTS = List.of("trades_instrument_fk");

    private static final String COLUMNS = "id, user_id, symbol, contract_size, tick_size, tick_value, digits,"
            + " quote_currency, seed_key, created_at, updated_at, version";
    private static final String INSERT = "INSERT INTO journal.instruments (id, created_at, updated_at, created_by,"
            + " updated_by, version, user_id, symbol, contract_size, tick_size, tick_value, digits, quote_currency,"
            + " seed_key) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    JdbcInstrumentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Instrument> page(UUID userId, int page, int size) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.instruments WHERE user_id = ?"
                        + " ORDER BY lower(symbol), id LIMIT ? OFFSET ?",
                (rs, row) -> instrument(rs),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId) {
        var count =
                jdbc.queryForObject("SELECT count(*) FROM journal.instruments WHERE user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public boolean any(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.instruments WHERE user_id = ?)", Boolean.class, userId));
    }

    @Override
    public Optional<Instrument> find(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.instruments WHERE user_id = ? AND id = ?",
                        (rs, row) -> instrument(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean symbolTaken(UUID userId, String symbol, UUID except) {
        if (except == null) {
            return Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM journal.instruments WHERE user_id = ? AND lower(symbol) = lower(?))",
                    Boolean.class,
                    userId,
                    symbol));
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.instruments WHERE user_id = ? AND lower(symbol) = lower(?)"
                        + " AND id <> ?)",
                Boolean.class,
                userId,
                symbol,
                except));
    }

    @Override
    public void insert(Instrument instrument, String actor) {
        try {
            jdbc.update(INSERT, values(instrument, actor));
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public int insertIfAbsent(List<Instrument> instruments, String actor) {
        var inserted = 0;
        for (var instrument : instruments) {
            inserted += jdbc.update(INSERT + " ON CONFLICT DO NOTHING", values(instrument, actor));
        }
        return inserted;
    }

    @Override
    public boolean update(Instrument instrument, long expectedVersion, String actor) {
        var spec = instrument.spec();
        try {
            return jdbc.update(
                            "UPDATE journal.instruments SET symbol = ?, contract_size = ?, tick_size = ?, tick_value = ?,"
                                    + " digits = ?, quote_currency = ?, updated_at = ?, updated_by = ?,"
                                    + " version = version + 1 WHERE user_id = ? AND id = ? AND version = ?",
                            spec.symbol(),
                            spec.contractSize(),
                            spec.tickSize(),
                            spec.tickValue(),
                            spec.digits(),
                            spec.quoteCurrency(),
                            Timestamp.from(instrument.updatedAt()),
                            actor,
                            instrument.userId(),
                            instrument.id(),
                            expectedVersion)
                    == 1;
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        try {
            return jdbc.update("DELETE FROM journal.instruments WHERE user_id = ? AND id = ?", userId, id) == 1;
        } catch (DataIntegrityViolationException violation) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(violation).getMessage());
            if (IN_USE_CONSTRAINTS.stream().anyMatch(message::contains)) {
                throw new InstrumentInUseException(violation);
            }
            throw violation;
        }
    }

    @Override
    public List<ExportedInstrument> allOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.instruments WHERE user_id = ? ORDER BY lower(symbol), id",
                (rs, row) -> {
                    var spec = instrument(rs).spec();
                    return new ExportedInstrument(
                            rs.getObject("id", UUID.class),
                            spec.symbol(),
                            Decimals.format(spec.contractSize()),
                            Decimals.format(spec.tickSize()),
                            Decimals.format(spec.tickValue()),
                            spec.digits(),
                            spec.quoteCurrency(),
                            rs.getString("seed_key") != null,
                            rs.getTimestamp("created_at").toInstant());
                },
                userId);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM journal.instruments WHERE user_id = ?", userId);
    }

    private static Object[] values(Instrument instrument, String actor) {
        var spec = instrument.spec();
        return new Object[] {
            instrument.id(),
            Timestamp.from(instrument.createdAt()),
            Timestamp.from(instrument.updatedAt()),
            actor,
            actor,
            instrument.userId(),
            spec.symbol(),
            spec.contractSize(),
            spec.tickSize(),
            spec.tickValue(),
            spec.digits(),
            spec.quoteCurrency(),
            instrument.seedKey()
        };
    }

    private static RuntimeException translated(DuplicateKeyException duplicate) {
        var message = String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
        if (message.contains(SYMBOL_CONSTRAINT)) {
            return new InstrumentSymbolTakenException(duplicate);
        }
        return duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }

    private static Instrument instrument(ResultSet rs) throws SQLException {
        var spec = new InstrumentSpec(
                rs.getString("symbol"),
                rs.getBigDecimal("contract_size"),
                rs.getBigDecimal("tick_size"),
                rs.getBigDecimal("tick_value"),
                rs.getInt("digits"),
                rs.getString("quote_currency"));
        return new Instrument(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                spec,
                rs.getString("seed_key"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }
}
