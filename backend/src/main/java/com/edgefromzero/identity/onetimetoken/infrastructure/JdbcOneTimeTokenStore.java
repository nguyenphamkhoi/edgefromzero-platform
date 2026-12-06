package com.edgefromzero.identity.onetimetoken.infrastructure;

import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOneTimeTokenStore implements OneTimeTokenStore {

    private final JdbcTemplate jdbc;

    JdbcOneTimeTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(OneTimeToken token) {
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, data, expires_at, used_at,"
                        + " created_at) VALUES (?, ?, ?, CAST(? AS JSONB), ?, ?, ?)",
                token.tokenHash(),
                token.purpose().name(),
                token.userId(),
                token.dataJson(),
                Timestamp.from(token.expiresAt()),
                token.usedAt() == null ? null : Timestamp.from(token.usedAt()),
                Timestamp.from(token.createdAt()));
    }
}
