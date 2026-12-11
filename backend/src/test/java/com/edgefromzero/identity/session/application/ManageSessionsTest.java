package com.edgefromzero.identity.session.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.domain.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** IDN-14 rules without Spring or a database; the stores and the audit recorder are the boundaries. */
class ManageSessionsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String CHROME =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private final MySessionStore store = mock(MySessionStore.class);
    private final SessionStore subjects = mock(SessionStore.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ManageSessions sessions =
            new ManageSessions(store, subjects, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID userId = UUID.randomUUID();

    @Test
    void list_twoSessions_labelsDevicesAndMarksOnlyTheCurrentOne() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        when(store.findLive(userId, NOW, 100))
                .thenReturn(List.of(
                        new MySessionStore.Row(first, CHROME, "203.0.113.9", NOW.minusSeconds(60), NOW),
                        new MySessionStore.Row(second, null, null, NOW.minusSeconds(900), NOW.minusSeconds(300))));

        var result = sessions.list(userId, second);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).device()).isEqualTo("Chrome on Windows");
        assertThat(result.get(0).ip()).isEqualTo("203.0.113.9");
        assertThat(result.get(0).current()).isFalse();
        assertThat(result.get(1).device()).isEqualTo("Unknown device");
        assertThat(result.get(1).current()).isTrue();
    }

    @Test
    void list_noSessionIdInTheToken_marksNoneAsCurrent() {
        when(store.findLive(userId, NOW, 100))
                .thenReturn(List.of(new MySessionStore.Row(UUID.randomUUID(), CHROME, null, NOW, NOW)));

        assertThat(sessions.list(userId, null)).allMatch(s -> !s.current());
    }

    @Test
    void revoke_ownLiveSession_auditsSessionRevokedWithTheMemberAsActor() {
        var sessionId = UUID.randomUUID();
        when(store.revokeOwned(userId, sessionId, NOW)).thenReturn(Optional.of(new MySessionStore.Revoked(CHROME)));
        when(subjects.findSubject(userId))
                .thenReturn(Optional.of(new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER), true)));

        sessions.revoke(userId, sessionId, "203.0.113.9");

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(org.mockito.ArgumentMatchers.eq("identity"), entry.capture());
        assertThat(entry.getValue().actorId()).isEqualTo(userId);
        assertThat(entry.getValue().actorLabel()).isEqualTo("ann");
        assertThat(entry.getValue().action()).isEqualTo("session.revoked");
        assertThat(entry.getValue().targetType()).isEqualTo("session");
        assertThat(entry.getValue().targetId()).isEqualTo(sessionId.toString());
        assertThat(entry.getValue().ip()).isEqualTo("203.0.113.9");
        assertThat(entry.getValue().after()).containsEntry("device", "Chrome on Windows");
    }

    @Test
    void revoke_unknownRevokedOrAnotherMembersSession_isNotFoundAndAuditsNothing() {
        var sessionId = UUID.randomUUID();
        when(store.revokeOwned(userId, sessionId, NOW)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sessions.revoke(userId, sessionId, null))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        verify(audit, never()).record(any(), any());
    }
}
