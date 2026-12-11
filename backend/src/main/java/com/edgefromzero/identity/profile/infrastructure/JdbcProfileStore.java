package com.edgefromzero.identity.profile.infrastructure;

import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.profile.application.ProfileStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProfileStore implements ProfileStore {

    private static final String SELECT = "SELECT id, email, email_verified_at, handle, display_name, bio, website_url,"
            + " time_zone, avatar_key, trust_level, status, handle_changed_at, created_at FROM identity.users"
            + " WHERE status <> 'DELETED' AND ";

    private final JdbcTemplate jdbc;

    JdbcProfileStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Row> findLiveForUpdate(UUID userId) {
        return one(SELECT + "id = ? FOR UPDATE", userId);
    }

    @Override
    public Optional<Row> findLive(UUID userId) {
        return one(SELECT + "id = ?", userId);
    }

    @Override
    public Optional<Row> findLiveByHandle(String handle) {
        return one(SELECT + "handle = ?", handle);
    }

    @Override
    public Set<String> roleNames(UUID userId) {
        return new HashSet<>(
                jdbc.queryForList("SELECT role FROM identity.user_roles WHERE user_id = ?", String.class, userId));
    }

    @Override
    public void update(UUID userId, Update update, Instant now) {
        try {
            jdbc.update(
                    "UPDATE identity.users SET display_name = ?, handle = ?, bio = ?, website_url = ?, time_zone = ?,"
                            + " handle_changed_at = ?, updated_at = ?, updated_by = ?, version = version + 1"
                            + " WHERE id = ?",
                    update.displayName(),
                    update.handle(),
                    update.bio(),
                    update.websiteUrl(),
                    update.timeZone(),
                    timestamp(update.handleChangedAt()),
                    Timestamp.from(now),
                    userId.toString(),
                    userId);
        } catch (DuplicateKeyException duplicate) {
            throw new AccountConflictException(AccountConflictException.Field.HANDLE, duplicate);
        }
    }

    @Override
    public void setAvatarKey(UUID userId, String avatarKey, Instant now) {
        jdbc.update(
                "UPDATE identity.users SET avatar_key = ?, updated_at = ?, updated_by = ?, version = version + 1"
                        + " WHERE id = ?",
                avatarKey,
                Timestamp.from(now),
                userId.toString(),
                userId);
    }

    private Optional<Row> one(String sql, Object arg) {
        return jdbc.query(sql, JdbcProfileStore::row, arg).stream().findFirst();
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getTimestamp("email_verified_at") != null,
                rs.getString("handle"),
                rs.getString("display_name"),
                rs.getString("bio"),
                rs.getString("website_url"),
                rs.getString("time_zone"),
                rs.getString("avatar_key"),
                rs.getInt("trust_level"),
                rs.getString("status"),
                instant(rs.getTimestamp("handle_changed_at")),
                instant(rs.getTimestamp("created_at")));
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
