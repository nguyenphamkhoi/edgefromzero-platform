package com.edgefromzero.identity.suggestion.infrastructure;

import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.suggestion.application.MemberSuggestion;
import com.edgefromzero.identity.suggestion.application.MemberSuggestionStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link MemberSuggestionStore} in one statement; handles are stored in lower case. */
@Repository
class JdbcMemberSuggestionStore implements MemberSuggestionStore {

    /** The module prefix of avatar keys ({@code public/identity/avatars/…}). */
    private static final String AVATAR_PREFIX = "identity";

    private final JdbcTemplate jdbc;

    JdbcMemberSuggestionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<MemberSuggestion> activeByHandlePrefix(String prefix, int limit, Instant now) {
        // "_" is a LIKE wildcard: escaped, so it matches only itself.
        var pattern = prefix.replace("_", "\\_") + "%";
        return jdbc.query(
                "SELECT u.handle, u.display_name, u.avatar_key FROM identity.users u"
                        + " WHERE u.status = 'ACTIVE' AND u.handle LIKE ? ESCAPE '\\'"
                        + " AND NOT EXISTS (SELECT 1 FROM identity.sanctions s WHERE s.user_id = u.id"
                        + " AND s.kind = 'BAN' AND s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?))"
                        + " ORDER BY u.handle LIMIT ?",
                (rs, row) -> {
                    var avatarKey = rs.getString("avatar_key");
                    return new MemberSuggestion(
                            rs.getString("handle"),
                            rs.getString("display_name"),
                            avatarKey == null
                                    ? null
                                    : StorageKey.parse(avatarKey, AVATAR_PREFIX).publicUrl());
                },
                pattern,
                Timestamp.from(now),
                limit);
    }
}
