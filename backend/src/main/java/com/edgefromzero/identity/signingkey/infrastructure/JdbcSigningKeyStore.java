package com.edgefromzero.identity.signingkey.infrastructure;

import com.edgefromzero.identity.signingkey.application.SigningKeyStore;
import com.edgefromzero.identity.signingkey.domain.SigningKey;
import com.edgefromzero.identity.signingkey.domain.SigningKeyStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSigningKeyStore implements SigningKeyStore {

    private final JdbcTemplate jdbc;

    JdbcSigningKeyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void demoteActiveExcept(String keepKid, Instant retireAfter) {
        jdbc.update(
                "UPDATE identity.signing_keys SET status = 'RETIRING', retire_after = ? WHERE status = 'ACTIVE'"
                        + " AND kid <> ?",
                utc(retireAfter),
                keepKid);
    }

    @Override
    public void activate(String kid, String publicJwk, String privateKeyFile, Instant now) {
        jdbc.update(
                "INSERT INTO identity.signing_keys (kid, status, public_jwk, private_key_file, activated_at, retire_after)"
                        + " VALUES (?, 'ACTIVE', ?::jsonb, ?, ?, NULL)"
                        + " ON CONFLICT (kid) DO UPDATE SET public_jwk = EXCLUDED.public_jwk,"
                        + " private_key_file = EXCLUDED.private_key_file, retire_after = NULL,"
                        + " activated_at = CASE WHEN identity.signing_keys.status = 'ACTIVE'"
                        + " THEN identity.signing_keys.activated_at ELSE EXCLUDED.activated_at END, status = 'ACTIVE'",
                kid,
                publicJwk,
                privateKeyFile,
                utc(now));
    }

    @Override
    public List<SigningKey> findPublished() {
        return jdbc.query(
                "SELECT kid, status, public_jwk::text AS public_jwk, private_key_file, activated_at, retire_after"
                        + " FROM identity.signing_keys WHERE status IN ('ACTIVE', 'RETIRING') ORDER BY activated_at DESC",
                (rs, row) -> map(rs));
    }

    @Override
    public int retireDue(Instant now) {
        return jdbc.update(
                "UPDATE identity.signing_keys SET status = 'RETIRED' WHERE status = 'RETIRING' AND retire_after <= ?",
                utc(now));
    }

    private static SigningKey map(ResultSet rs) throws SQLException {
        var retireAfter = rs.getObject("retire_after", OffsetDateTime.class);
        return new SigningKey(
                rs.getString("kid"),
                SigningKeyStatus.valueOf(rs.getString("status")),
                rs.getString("public_jwk"),
                rs.getString("private_key_file"),
                rs.getObject("activated_at", OffsetDateTime.class).toInstant(),
                retireAfter == null ? null : retireAfter.toInstant());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
