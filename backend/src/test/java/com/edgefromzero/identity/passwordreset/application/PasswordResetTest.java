package com.edgefromzero.identity.passwordreset.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.CommonPasswords;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.passwordreset.application.PasswordResetEvents.PasswordResetRequested;
import com.edgefromzero.identity.role.application.RoleChangeEvents.UserChanged;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PasswordResetTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final String PUBLIC_URL = "https://beta.example.test";
    private static final String GOOD_PASSWORD = "a-long-new-passphrase";

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeOneTimeTokens tokens = new FakeOneTimeTokens();
    private final FakeAccounts accounts = new FakeAccounts();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
    private final AttemptCounterReset reset = mock(AttemptCounterReset.class);
    private final Map<String, AttemptState> attempts = new HashMap<>();
    private final List<String> hashed = new ArrayList<>();
    private ForgotPassword forgot;
    private SetPassword setPassword;

    @BeforeEach
    void setUp() {
        AttemptCounters counters = (key, window, now) -> attempts.merge(
                key, new AttemptState(1, now), (old, ignored) -> new AttemptState(old.count() + 1, old.windowStart()));
        PasswordHasher hasher = raw -> {
            hashed.add(raw);
            return "hash-of-" + raw;
        };
        var issuer = new ResetIssuer(tokens, outbox, clock, PUBLIC_URL + "/");
        forgot = new ForgotPassword(accounts, counters, hasher, issuer, clock);
        var setter = new PasswordSetter(tokens, accounts, sessions, reset, outbox, audit, clock);
        setPassword = new SetPassword(new PasswordPolicy(CommonPasswords.load()), hasher, setter);
    }

    private UUID account(String email, AccountStatus status) {
        var id = UUID.randomUUID();
        accounts.statuses.put(id, status);
        accounts.emails.put(email, id);
        return id;
    }

    private String token(UUID userId, TokenPurpose purpose, Duration lifetime) {
        var issued = OneTimeToken.issue(purpose, userId, null, clock.instant(), lifetime);
        tokens.save(issued.token());
        return issued.raw();
    }

    // forgot

    @Test
    void forgot_knownAccount_expiresOldLinksAndPublishesASensitiveEventWithTheFragmentLink() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var oldRaw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        forgot.forgot(" Bob@Example.com ");

        var event = ArgumentCaptor.forClass(PasswordResetRequested.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.password-reset-requested"), eq(1), event.capture());
        var requested = event.getValue();
        assertThat(requested.userId()).isEqualTo(id);
        assertThat(requested.email()).isEqualTo("bob@example.com");
        assertThat(requested.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        var prefix = PUBLIC_URL + "/reset-password#token=";
        assertThat(requested.link()).startsWith(prefix);
        assertThat(requested.toString()).doesNotContain("bob@example.com").doesNotContain("token=");
        assertThat(hashed).isEmpty();
        setPassword.reset(requested.link().substring(prefix.length()), GOOD_PASSWORD, "10.0.0.1");
        assertTokenInvalid(oldRaw);
    }

    @Test
    void forgot_unknownEmail_sendsNothingAndSpendsOneBcryptCheck() {
        forgot.forgot("nobody@example.com");

        verifyNoInteractions(outbox);
        assertThat(hashed).hasSize(1);
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void forgot_deletedAccount_sendsNothingAndSpendsOneBcryptCheck() {
        // a deleted account has no live row, so the store does not return it
        forgot.forgot("gone@example.com");

        verifyNoInteractions(outbox);
        assertThat(hashed).hasSize(1);
    }

    @Test
    void forgot_fourthRequestInTheHour_sendsNothingAndSpendsOneBcryptCheck() {
        account("bob@example.com", AccountStatus.ACTIVE);

        for (var i = 0; i < 5; i++) {
            forgot.forgot("bob@example.com");
        }

        verify(outbox, times(3)).publishSensitive(any(), any(), anyInt(), any());
        assertThat(hashed).hasSize(2);
    }

    @Test
    void forgot_otherAccount_hasItsOwnCounter() {
        account("a@example.com", AccountStatus.ACTIVE);
        account("b@example.com", AccountStatus.ACTIVE);
        for (var i = 0; i < 3; i++) {
            forgot.forgot("a@example.com");
        }

        forgot.forgot("b@example.com");

        verify(outbox, times(4)).publishSensitive(any(), any(), anyInt(), any());
    }

    @Test
    void forgot_invalidAddress_isValidationFailed() {
        assertThatThrownBy(() -> forgot.forgot("not-an-email"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(outbox);
    }

    // reset

    @Test
    void reset_validToken_storesPasswordRevokesSessionsClearsCounterActivatesAndAudits() {
        var id = account("bob@example.com", AccountStatus.PENDING_VERIFICATION);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        setPassword.reset(raw, GOOD_PASSWORD, "10.0.0.1");

        assertThat(accounts.hashes.get(id)).isEqualTo("hash-of-" + GOOD_PASSWORD);
        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.ACTIVE);
        assertThat(accounts.verifiedAt).containsKey(id);
        verify(sessions).revokeAllSessions(id, NOW);
        verify(reset).clear(AttemptKeys.loginByAccount("bob@example.com"));
        var changed = ArgumentCaptor.forClass(UserChanged.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), changed.capture());
        assertThat(changed.getValue()).isEqualTo(new UserChanged(id, List.of("status")));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.password-reset");
        assertThat(entry.getValue().actorId()).isEqualTo(id);
        assertThat(entry.getValue().targetId()).isEqualTo(id.toString());
        assertThat(entry.getValue().ip()).isEqualTo("10.0.0.1");
        assertThat(entry.getValue().toString()).doesNotContain(GOOD_PASSWORD);
    }

    @Test
    void reset_activeAccount_keepsStatusAndPublishesNoStatusChange() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        setPassword.reset(raw, GOOD_PASSWORD, null);

        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.ACTIVE);
        verify(outbox, never()).publish(any(), any(), anyInt(), any());
        verify(sessions).revokeAllSessions(id, NOW);
    }

    @Test
    void reset_accountWithoutCredential_createsTheCredential() {
        var id = account("oauth@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));
        assertThat(accounts.hashes).doesNotContainKey(id);

        setPassword.reset(raw, GOOD_PASSWORD, null);

        assertThat(accounts.hashes).containsKey(id);
    }

    @Test
    void reset_sameTokenTwice_secondIsTokenInvalid() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));
        setPassword.reset(raw, GOOD_PASSWORD, null);

        assertTokenInvalid(raw);
        verify(sessions, times(1)).revokeAllSessions(any(), any());
    }

    @Test
    void reset_expiredToken_isTokenInvalidAndChangesNothing() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));
        clock.set(NOW.plus(Duration.ofMinutes(30)));

        assertTokenInvalid(raw);
        assertThat(accounts.hashes).isEmpty();
        verifyNoInteractions(sessions, audit);
    }

    @Test
    void reset_tokenOfAnotherPurpose_isTokenInvalid() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.VERIFY_EMAIL, Duration.ofHours(1));

        assertTokenInvalid(raw);
    }

    @Test
    void reset_weakPassword_isPasswordTooWeakAndKeepsTheToken() {
        var id = account("bob@example.com", AccountStatus.ACTIVE);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        assertThatThrownBy(() -> setPassword.reset(raw, "short", null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.PASSWORD_TOO_WEAK));

        setPassword.reset(raw, GOOD_PASSWORD, null); // the link still works
        assertThat(accounts.hashes).containsKey(id);
    }

    @Test
    void reset_deletedAccount_isTokenInvalid() {
        var raw = token(UUID.randomUUID(), TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        assertTokenInvalid(raw);
    }

    // invitation

    @Test
    void acceptInvitation_validToken_setsPasswordAndActivatesTheAccount() {
        var id = account("admin@example.com", AccountStatus.PENDING_VERIFICATION);
        var raw = token(id, TokenPurpose.INVITATION, Duration.ofDays(7));

        setPassword.acceptInvitation(raw, GOOD_PASSWORD, null);

        assertThat(accounts.hashes).containsKey(id);
        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.ACTIVE);
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.invitation-accepted");
    }

    @Test
    void acceptInvitation_aResetToken_isTokenInvalid() {
        var id = account("admin@example.com", AccountStatus.PENDING_VERIFICATION);
        var raw = token(id, TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        assertThatThrownBy(() -> setPassword.acceptInvitation(raw, GOOD_PASSWORD, null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    @Test
    void acceptInvitation_sameTokenTwice_secondIsTokenInvalid() {
        var id = account("admin@example.com", AccountStatus.PENDING_VERIFICATION);
        var raw = token(id, TokenPurpose.INVITATION, Duration.ofDays(7));
        setPassword.acceptInvitation(raw, GOOD_PASSWORD, null);

        assertThatThrownBy(() -> setPassword.acceptInvitation(raw, GOOD_PASSWORD, null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    private void assertTokenInvalid(String raw) {
        assertThatThrownBy(() -> setPassword.reset(raw, GOOD_PASSWORD, null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            this.now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final class FakeAccounts implements AccountStore, PasswordAccounts {
        final Map<UUID, AccountStatus> statuses = new HashMap<>();
        final Map<String, UUID> emails = new HashMap<>();
        final Map<UUID, String> hashes = new HashMap<>();
        final Map<UUID, Instant> verifiedAt = new HashMap<>();

        @Override
        public Optional<ExistingAccount> findLiveByEmail(EmailAddress email) {
            var id = emails.get(email.value());
            return id == null ? Optional.empty() : Optional.of(new ExistingAccount(id, "Name of " + email.value()));
        }

        @Override
        public void insert(Account account, String passwordHash) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<LiveAccount> lockLive(UUID id) {
            var status = statuses.get(id);
            if (status == null) {
                return Optional.empty();
            }
            var email = emails.entrySet().stream()
                    .filter(e -> e.getValue().equals(id))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElseThrow();
            return Optional.of(new LiveAccount(id, email, "handle", status));
        }

        @Override
        public void setPassword(UUID id, String passwordHash, AccountStatus status, Instant now) {
            hashes.put(id, passwordHash);
            statuses.put(id, status);
            verifiedAt.putIfAbsent(id, now);
        }
    }
}
