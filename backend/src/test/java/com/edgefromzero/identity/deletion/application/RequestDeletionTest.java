package com.edgefromzero.identity.deletion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.accountchange.application.ChangeAccounts;
import com.edgefromzero.identity.accountchange.application.CurrentPasswordGate;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.deletion.FakeDeletionStore;
import com.edgefromzero.identity.deletion.application.DeletionEvents.DeletionScheduled;
import com.edgefromzero.identity.role.FakeRoleStore;
import com.edgefromzero.identity.role.application.RoleErrorCode;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RequestDeletionTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String PASSWORD = "the-current-passphrase";

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeDeletionStore store = new FakeDeletionStore();
    private final FakeRoleStore roles = new FakeRoleStore();
    private final ChangeAccounts accounts = mock(ChangeAccounts.class);
    private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Map<String, AttemptState> attempts = new HashMap<>();
    private RequestDeletion deletion;
    private UUID me;

    @BeforeEach
    void setUp() {
        AttemptCounters counters = (key, window, now) -> attempts.merge(
                key, new AttemptState(1, now), (old, ignored) -> new AttemptState(old.count() + 1, old.windowStart()));
        var gate = new CurrentPasswordGate(
                accounts,
                counters,
                mock(AttemptCounterReset.class),
                (raw, hash) -> hash.equals("hash-of-" + raw),
                clock);
        var writer = new RequestDeletion.Writer(
                store, roles, sessions, outbox, audit, clock, Duration.ofDays(7), "https://beta.example.test/");
        deletion = new RequestDeletion(accounts, gate, store, writer, clock, Duration.ofMinutes(10));
        me = member("ada", "hash-of-" + PASSWORD, Role.MEMBER);
    }

    private UUID member(String handle, String hash, Role... held) {
        var id = roles.add(handle, held);
        store.add(id, handle, AccountStatus.ACTIVE, null);
        when(accounts.findLive(id))
                .thenReturn(Optional.of(new ChangeAccounts.Subject(
                        id, handle + "@example.test", handle, "Ada", AccountStatus.ACTIVE, hash)));
        return id;
    }

    private static void assertCode(Throwable thrown, Object code) {
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void request_rightPassword_schedulesRevokesSessionsAndWritesEventAndAudit() {
        var sid = UUID.randomUUID();

        var scheduled = deletion.request(me, sid, PASSWORD, "10.0.0.1");

        assertThat(scheduled.deletionDueAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(store.rows.get(me).status).isEqualTo(AccountStatus.DELETION_SCHEDULED);
        assertThat(store.rows.get(me).dueAt).isEqualTo(NOW.plus(Duration.ofDays(7)));
        verify(sessions).revokeAllSessions(me, NOW);
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.deletion-scheduled"), eq(1), payload.capture());
        var event = (DeletionScheduled) payload.getValue();
        assertThat(event.userId()).isEqualTo(me);
        assertThat(event.email()).isEqualTo("ada@example.test");
        assertThat(event.deletionDueAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(event.loginUrl()).isEqualTo("https://beta.example.test/login");
        assertThat(event.toString()).doesNotContain("ada@example.test");
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.deletion-requested");
        assertThat(entry.getValue().actorId()).isEqualTo(me);
        assertThat(entry.getValue().after()).isEqualTo(Map.of("deletionDueAt", "2026-12-17T10:00:00Z"));
    }

    @Test
    void request_wrongPassword_isCurrentPasswordInvalidAndChangesNothing() {
        assertThatThrownBy(() -> deletion.request(me, UUID.randomUUID(), "wrong", "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.CURRENT_PASSWORD_INVALID));

        assertThat(store.rows.get(me).status).isEqualTo(AccountStatus.ACTIVE);
        assertThat(attempts).containsKey(AttemptKeys.passwordByAccount(me));
        verifyNoInteractions(sessions, outbox, audit);
    }

    @Test
    void request_missingPassword_isCurrentPasswordInvalidAndIsCounted() {
        assertThatThrownBy(() -> deletion.request(me, UUID.randomUUID(), null, "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.CURRENT_PASSWORD_INVALID));

        assertThat(attempts.get(AttemptKeys.passwordByAccount(me)).count()).isEqualTo(1);
    }

    @Test
    void request_sixthAttemptWithinTheWindow_isRateLimitedEvenWithTheRightPassword() {
        for (var i = 0; i < 5; i++) {
            assertThatThrownBy(() -> deletion.request(me, UUID.randomUUID(), "wrong", "ip"))
                    .satisfies(e -> assertCode(e, IdentityErrorCode.CURRENT_PASSWORD_INVALID));
        }

        assertThatThrownBy(() -> deletion.request(me, UUID.randomUUID(), PASSWORD, "ip"))
                .isInstanceOf(RateLimitedException.class);
        assertThat(store.rows.get(me).status).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void request_accountWithoutPasswordAndFreshSession_isScheduled() {
        var oauth = member("oauthy", null, Role.MEMBER);
        var sid = UUID.randomUUID();
        store.liveSessions.put(sid, NOW.minus(Duration.ofMinutes(9)));

        var scheduled = deletion.request(oauth, sid, null, "ip");

        assertThat(scheduled.deletionDueAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(attempts).isEmpty();
    }

    @Test
    void request_accountWithoutPasswordAndStaleSession_isRecentLoginRequired() {
        var oauth = member("oauthy", null, Role.MEMBER);
        var sid = UUID.randomUUID();
        store.liveSessions.put(sid, NOW.minus(Duration.ofMinutes(10)));

        assertThatThrownBy(() -> deletion.request(oauth, sid, null, "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.RECENT_LOGIN_REQUIRED));

        assertThat(store.rows.get(oauth).status).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void request_accountWithoutPasswordAndFreshSessionThatGrewStale_isRecentLoginRequiredWhenTheClockMoves() {
        var oauth = member("oauthy", null, Role.MEMBER);
        var sid = UUID.randomUUID();
        store.liveSessions.put(sid, NOW);
        clock.advance(Duration.ofMinutes(11));

        assertThatThrownBy(() -> deletion.request(oauth, sid, null, "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.RECENT_LOGIN_REQUIRED));
    }

    @Test
    void request_accountWithoutPasswordAndUnknownOrRevokedSession_isRecentLoginRequired() {
        var oauth = member("oauthy", null, Role.MEMBER);

        assertThatThrownBy(() -> deletion.request(oauth, UUID.randomUUID(), null, "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.RECENT_LOGIN_REQUIRED));
        assertThatThrownBy(() -> deletion.request(oauth, null, null, "ip"))
                .satisfies(e -> assertCode(e, IdentityErrorCode.RECENT_LOGIN_REQUIRED));
    }

    @Test
    void request_lastAdministrator_isRefusedUnderTheAdministratorLock() {
        var admin = member("root", "hash-of-" + PASSWORD, Role.MEMBER, Role.ADMIN);

        assertThatThrownBy(() -> deletion.request(admin, UUID.randomUUID(), PASSWORD, "ip"))
                .satisfies(e -> assertCode(e, RoleErrorCode.LAST_ADMINISTRATOR));

        assertThat(store.rows.get(admin).status).isEqualTo(AccountStatus.ACTIVE);
        assertThat(roles.locks).isEqualTo(1);
        verify(sessions, never()).revokeAllSessions(any(), any());
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void request_administratorWhenAnotherOneExists_isScheduled() {
        var admin = member("root", "hash-of-" + PASSWORD, Role.MEMBER, Role.ADMIN);
        member("second", "hash-of-x", Role.MEMBER, Role.ADMIN);

        deletion.request(admin, UUID.randomUUID(), PASSWORD, "ip");

        assertThat(store.rows.get(admin).status).isEqualTo(AccountStatus.DELETION_SCHEDULED);
    }

    @Test
    void request_alreadyScheduled_keepsTheDateAndWritesNothingTwice() {
        deletion.request(me, UUID.randomUUID(), PASSWORD, "ip");
        clock.advance(Duration.ofHours(1));

        var again = deletion.request(me, UUID.randomUUID(), PASSWORD, "ip");

        assertThat(again.deletionDueAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        verify(outbox).publishSensitive(any(), any(), eq(1), any());
        verify(audit).record(any(), any());
    }

    @Test
    void request_unknownAccount_isUnauthenticated() {
        var ghost = UUID.randomUUID();
        when(accounts.findLive(ghost)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deletion.request(ghost, null, PASSWORD, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode())
                                .isEqualTo(com.edgefromzero.common.error.CommonErrorCode.UNAUTHENTICATED));
    }
}
