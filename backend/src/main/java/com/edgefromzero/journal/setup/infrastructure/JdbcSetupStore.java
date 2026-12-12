package com.edgefromzero.journal.setup.infrastructure;

import com.edgefromzero.journal.setup.application.ActiveFilter;
import com.edgefromzero.journal.setup.application.SetupInUseException;
import com.edgefromzero.journal.setup.application.SetupNameTakenException;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import com.edgefromzero.journal.setup.domain.Timeframe;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class JdbcSetupStore implements SetupStore {

    static final String NAME_CONSTRAINT = "setups_user_name_uq";
    /** The foreign key of {@code journal.trades} (JRN-02) that refuses the deletion of a Setup a Trade uses. */
    static final String TRADES_CONSTRAINT = "trades_setup_fk";

    private static final String COLUMNS = "id, user_id, name, description, timeframes::text AS timeframes,"
            + " rules::text AS rules, confluences::text AS confluences, active, created_at, updated_at, version";
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcSetupStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<Setup> findOwned(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.setups WHERE user_id = ? AND id = ?",
                        (rs, row) -> setup(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public List<Setup> pageOf(UUID userId, ActiveFilter filter, int page, int size) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.setups WHERE user_id = ?" + activeClause(filter)
                        + " ORDER BY lower(name), name, id LIMIT ? OFFSET ?",
                (rs, row) -> setup(rs),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId, ActiveFilter filter) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM journal.setups WHERE user_id = ?" + activeClause(filter), Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM journal.setups WHERE user_id = ? AND name = ?"
                        + " AND (?::uuid IS NULL OR id <> ?::uuid))",
                Boolean.class,
                userId,
                name,
                exceptId,
                exceptId));
    }

    @Override
    public void insert(Setup setup, String actor) {
        var details = setup.details();
        try {
            jdbc.update(
                    "INSERT INTO journal.setups (id, created_at, updated_at, created_by, updated_by, version, user_id,"
                            + " name, description, timeframes, rules, confluences, active)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?)",
                    setup.id(),
                    Timestamp.from(setup.createdAt()),
                    Timestamp.from(setup.updatedAt()),
                    actor,
                    actor,
                    setup.version(),
                    setup.userId(),
                    details.name(),
                    details.description(),
                    json(details.timeframes().stream().map(Timeframe::name).toList()),
                    json(details.rules()),
                    json(details.confluences()),
                    setup.active());
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public boolean update(Setup setup, long expectedVersion, String actor) {
        var details = setup.details();
        try {
            return jdbc.update(
                            "UPDATE journal.setups SET name = ?, description = ?, timeframes = ?::jsonb,"
                                    + " rules = ?::jsonb, confluences = ?::jsonb, active = ?, updated_at = ?,"
                                    + " updated_by = ?, version = version + 1"
                                    + " WHERE user_id = ? AND id = ? AND version = ?",
                            details.name(),
                            details.description(),
                            json(details.timeframes().stream()
                                    .map(Timeframe::name)
                                    .toList()),
                            json(details.rules()),
                            json(details.confluences()),
                            setup.active(),
                            Timestamp.from(setup.updatedAt()),
                            actor,
                            setup.userId(),
                            setup.id(),
                            expectedVersion)
                    == 1;
        } catch (DuplicateKeyException duplicate) {
            throw translated(duplicate);
        }
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        try {
            return jdbc.update("DELETE FROM journal.setups WHERE user_id = ? AND id = ?", userId, id) == 1;
        } catch (DataIntegrityViolationException violation) {
            if (mentions(violation, TRADES_CONSTRAINT)) {
                throw new SetupInUseException(violation);
            }
            throw violation;
        }
    }

    @Override
    public List<Setup> findAllOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.setups WHERE user_id = ? ORDER BY lower(name), name, id",
                (rs, row) -> setup(rs),
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.setups WHERE user_id = ?", userId);
    }

    private static String activeClause(ActiveFilter filter) {
        return switch (filter) {
            case ACTIVE -> " AND active";
            case RETIRED -> " AND NOT active";
            case ALL -> "";
        };
    }

    private static RuntimeException translated(DuplicateKeyException duplicate) {
        if (mentions(duplicate, NAME_CONSTRAINT)) {
            return new SetupNameTakenException(duplicate);
        }
        return duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }

    private static boolean mentions(DataIntegrityViolationException violation, String constraint) {
        return String.valueOf(
                        NestedExceptionUtils.getMostSpecificCause(violation).getMessage())
                .contains(constraint);
    }

    private Setup setup(ResultSet rs) throws SQLException {
        var details = new SetupDetails(
                rs.getString("name"),
                rs.getString("description"),
                strings(rs.getString("timeframes")).stream()
                        .map(Timeframe::valueOf)
                        .toList(),
                strings(rs.getString("rules")),
                strings(rs.getString("confluences")));
        return new Setup(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                details,
                rs.getBoolean("active"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }

    private String json(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A setup list could not be written as JSON", e);
        }
    }

    private List<String> strings(String json) {
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable list of a stored setup", e);
        }
    }
}
