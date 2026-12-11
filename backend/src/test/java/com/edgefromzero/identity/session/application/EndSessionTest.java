package com.edgefromzero.identity.session.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** IDN-05 rules without Spring or a database; the stores and the audit recorder are the boundaries. */
class EndSessionTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final RefreshTokenStore tokens = mock(RefreshTokenStore.class);
    private final SessionStore sessions = mock(SessionStore.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final EndSession end = new EndSession(tokens, sessions, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    @Test
    void logout_knownToken_revokesItsSession() {
        var secret = RefreshTokenSecret.generate();
        when(tokens.lockByHash(secret.hash()))
                .thenReturn(Optional.of(new RefreshTokenStore.TokenRow(
                        secret.hash(), sessionId, userId, NOW.plusSeconds(60), null, null, false)));

        end.logout(secret.raw());

        verify(tokens).revokeSession(sessionId, NOW);
    }

    @Test
    void logout_usedTokenOfAnEndedSession_stillAsksForARevokeWhichIsIdempotent() {
        var secret = RefreshTokenSecret.generate();
        when(tokens.lockByHash(secret.hash()))
                .thenReturn(Optional.of(new RefreshTokenStore.TokenRow(
                        secret.hash(), sessionId, userId, NOW.plusSeconds(60), NOW, NOW, false)));

        end.logout(secret.raw());

        verify(tokens).revokeSession(sessionId, NOW);
    }

    @Test
    void logout_missingBlankOrUnknownCookie_changesNothing() {
        when(tokens.lockByHash(any())).thenReturn(Optional.empty());

        end.logout(null);
        end.logout("  ");
        end.logout("never-issued");

        verify(tokens, never()).revokeSession(any(), any());
        verify(audit, never()).record(any(), any());
    }

    @Test
    void logoutEverywhere_revokesAllAndAuditsWithTheMemberAsActor() {
        when(tokens.revokeAllSessions(userId, NOW)).thenReturn(2);
        when(sessions.findSubject(userId))
                .thenReturn(Optional.of(new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER), true)));

        end.logoutEverywhere(userId, "203.0.113.9");

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().actorId()).isEqualTo(userId);
        assertThat(entry.getValue().actorLabel()).isEqualTo("ann");
        assertThat(entry.getValue().action()).isEqualTo("session.all-revoked");
        assertThat(entry.getValue().targetId()).isEqualTo(userId.toString());
        assertThat(entry.getValue().ip()).isEqualTo("203.0.113.9");
        assertThat(entry.getValue().after()).containsEntry("revokedSessions", 2);
    }
}
