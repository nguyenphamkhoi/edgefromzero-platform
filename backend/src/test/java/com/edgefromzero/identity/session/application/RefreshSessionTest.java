package com.edgefromzero.identity.session.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Path;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** IDN-04 rules without Spring or a database: rotation, race window, reuse, refusals. */
class RefreshSessionTest {

    private static final String IP = "203.0.113.9";

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
    private final FakeStore store = new FakeStore();
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final Set<UUID> bannedAccounts = new java.util.HashSet<>();
    private RefreshSession refresh;

    @BeforeEach
    void setUp() {
        PemKeyFiles.generate(dir, "k1");
        var keys = new SigningKeys(
                new InMemoryStore(), new SigningKeySettings(dir, "k1", false, Duration.ofMinutes(15)), clock);
        keys.activateConfiguredKey();
        JWKSource<SecurityContext> source = (selector, context) -> selector.select(new JWKSet(keys.activeKey()));
        var issuer = new AccessTokenIssuer(
                new NimbusJwtEncoder(source), keys, clock, "https://beta.example.test", Duration.ofMinutes(15));
        var starter = new SessionStarter(store, issuer, clock);
        refresh = new RefreshSession(
                store, store, starter, audit, clock, Duration.ofSeconds(10), (id, now) -> bannedAccounts.contains(id));
        store.subjects.put(userId, new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER), true));
        store.sessions.put(sessionId, new Session(userId, null, true));
    }

    private String issueToken(Instant expiresAt) {
        var secret = RefreshTokenSecret.generate();
        store.tokens.put(secret.hash(), new Token(secret.hash(), sessionId, expiresAt, null, null));
        return secret.raw();
    }

    private String liveToken() {
        return issueToken(clock.instant().plus(Duration.ofDays(30)));
    }

    private RefreshSession.Result call(String raw) {
        return refresh.refresh(new RefreshSession.Command(raw, IP));
    }

    @Test
    void refresh_liveToken_rotatesIt() throws ParseException {
        var raw = liveToken();

        var result = call(raw);

        var rotated = (RefreshSession.Rotated) result;
        assertThat(rotated.refreshToken()).isNotEqualTo(raw);
        assertThat(rotated.expiresIn()).isEqualTo(900);
        var old = store.tokens.get(RefreshTokenSecret.hash(raw));
        var next = store.tokens.get(RefreshTokenSecret.hash(rotated.refreshToken()));
        assertThat(old.usedAt()).isEqualTo(clock.instant());
        assertThat(old.replacedBy()).isEqualTo(next.hash());
        assertThat(next.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofDays(30)));
        assertThat(next.usedAt()).isNull();
        assertThat(store.sessions.get(sessionId).ip()).isEqualTo(IP);
        assertThat(store.lastUsed).isEqualTo(clock.instant());
        var claims = SignedJWT.parse(rotated.accessToken()).getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(userId.toString());
        assertThat(claims.getClaim("sid")).isEqualTo(sessionId.toString());
        assertThat(claims.getBooleanClaim("mfa")).isTrue();
    }

    @Test
    void refresh_roleChangedSinceLogin_newTokenCarriesTheCurrentRoles() throws ParseException {
        var raw = liveToken();
        store.subjects.put(userId, new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER, Role.ADMIN), true));

        var rotated = (RefreshSession.Rotated) call(raw);

        var roles = SignedJWT.parse(rotated.accessToken()).getJWTClaimsSet().getStringListClaim("roles");
        assertThat(roles).contains("ADMIN");
    }

    @Test
    void refresh_missingBlankOrUnknownToken_isInvalid() {
        assertThat(call(null)).isInstanceOf(RefreshSession.Invalid.class);
        assertThat(call("  ")).isInstanceOf(RefreshSession.Invalid.class);
        assertThat(call("never-issued")).isInstanceOf(RefreshSession.Invalid.class);
    }

    @Test
    void refresh_expiredToken_isInvalidAndNothingChanges() {
        var raw = issueToken(clock.instant().minusSeconds(1));

        assertThat(call(raw)).isInstanceOf(RefreshSession.Invalid.class);

        assertThat(store.tokens).hasSize(1);
        assertThat(store.tokens.get(RefreshTokenSecret.hash(raw)).usedAt()).isNull();
    }

    @Test
    void refresh_usedTokenWithinTheRaceWindow_isInvalidWithoutRevokingTheSession() {
        var raw = liveToken();
        call(raw);
        clock.advance(Duration.ofSeconds(9));

        var second = call(raw);

        assertThat(second).isInstanceOf(RefreshSession.Invalid.class);
        assertThat(store.sessions.get(sessionId).revokedAt()).isNull();
        assertThat(store.tokens).hasSize(2);
        verify(audit, never()).record(eq("identity"), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refresh_usedTokenAfterTheRaceWindow_revokesTheSessionAndAudits() {
        var raw = liveToken();
        var rotated = (RefreshSession.Rotated) call(raw);
        clock.advance(Duration.ofSeconds(10));

        var second = call(raw);

        assertThat(second).isEqualTo(new RefreshSession.Reused(sessionId));
        assertThat(store.sessions.get(sessionId).revokedAt()).isEqualTo(clock.instant());
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("session.token-reused");
        assertThat(entry.getValue().actorId()).isNull();
        assertThat(entry.getValue().actorLabel()).isEqualTo("system");
        assertThat(entry.getValue().targetType()).isEqualTo("user");
        assertThat(entry.getValue().targetId()).isEqualTo(userId.toString());
        assertThat(entry.getValue().after()).isEqualTo(Map.of("sessionId", sessionId.toString()));
        // the newer token of the family died with the session
        assertThat(call(rotated.refreshToken())).isInstanceOf(RefreshSession.Invalid.class);
    }

    @Test
    void refresh_revokedSession_isInvalidAndNothingIsRevokedOrAudited() {
        var raw = liveToken();
        store.sessions.put(sessionId, new Session(userId, null, true).revokedAt(Instant.parse("2026-12-07T09:00:00Z")));

        assertThat(call(raw)).isInstanceOf(RefreshSession.Invalid.class);

        verify(audit, never()).record(eq("identity"), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refresh_deletedAccount_isInvalid() {
        var raw = liveToken();
        store.subjects.remove(userId);

        assertThat(call(raw)).isInstanceOf(RefreshSession.Invalid.class);

        assertThat(store.tokens.get(RefreshTokenSecret.hash(raw)).usedAt()).isNull();
    }

    @Test
    void refresh_activelyBannedAccount_isInvalidAndTheTokenStaysUnused() {
        var raw = liveToken();
        bannedAccounts.add(userId);

        assertThat(call(raw)).isInstanceOf(RefreshSession.Invalid.class);

        assertThat(store.tokens.get(RefreshTokenSecret.hash(raw)).usedAt()).isNull();
    }

    @Test
    void refresh_banThatWasLifted_rotatesAgain() {
        var raw = liveToken();
        bannedAccounts.add(userId);
        call(raw);
        bannedAccounts.clear();

        assertThat(call(raw)).isInstanceOf(RefreshSession.Rotated.class);
    }

    private record Session(UUID userId, Instant revokedAt, boolean mfaPassed, String ip) {
        Session(UUID userId, String ip, boolean mfaPassed) {
            this(userId, null, mfaPassed, ip);
        }

        Session revokedAt(Instant at) {
            return new Session(userId, at, mfaPassed, ip);
        }
    }

    private record Token(String hash, UUID sessionId, Instant expiresAt, Instant usedAt, String replacedBy) {}

    private static final class FakeStore implements RefreshTokenStore, SessionStore {
        final Map<UUID, Subject> subjects = new HashMap<>();
        final Map<UUID, Session> sessions = new HashMap<>();
        final Map<String, Token> tokens = new HashMap<>();
        Instant lastUsed;

        @Override
        public Optional<TokenRow> lockByHash(String tokenHash) {
            var token = tokens.get(tokenHash);
            if (token == null) {
                return Optional.empty();
            }
            var session = sessions.get(token.sessionId());
            return Optional.of(new TokenRow(
                    token.hash(),
                    token.sessionId(),
                    session.userId(),
                    token.expiresAt(),
                    token.usedAt(),
                    session.revokedAt(),
                    session.mfaPassed()));
        }

        @Override
        public void markUsed(String tokenHash, Instant usedAt, String replacedByHash) {
            var t = tokens.get(tokenHash);
            tokens.put(tokenHash, new Token(t.hash(), t.sessionId(), t.expiresAt(), usedAt, replacedByHash));
        }

        @Override
        public void touchSession(UUID sessionId, Instant now, String ip) {
            var s = sessions.get(sessionId);
            sessions.put(sessionId, new Session(s.userId(), s.revokedAt(), s.mfaPassed(), ip == null ? s.ip() : ip));
            lastUsed = now;
        }

        @Override
        public void revokeSession(UUID sessionId, Instant now) {
            sessions.put(sessionId, sessions.get(sessionId).revokedAt(now));
        }

        @Override
        public int revokeOtherSessions(UUID userId, UUID keepSessionId, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int revokeAllSessions(UUID userId, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Subject> findSubject(UUID userId) {
            return Optional.ofNullable(subjects.get(userId));
        }

        @Override
        public void insertSession(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed, Instant now) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void insertRefreshToken(String tokenHash, UUID sessionId, Instant issuedAt, Instant expiresAt) {
            tokens.put(tokenHash, new Token(tokenHash, sessionId, expiresAt, null, null));
        }

        @Override
        public void markLogin(UUID userId, Instant now) {
            throw new UnsupportedOperationException();
        }
    }
}
