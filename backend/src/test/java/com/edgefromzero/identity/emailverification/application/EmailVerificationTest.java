package com.edgefromzero.identity.emailverification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.application.RegistrationEvents.VerificationRequested;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.application.RoleChangeEvents.UserChanged;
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

class EmailVerificationTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final String PUBLIC_URL = "https://beta.example.test";

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeOneTimeTokens tokens = new FakeOneTimeTokens();
    private final FakeAccounts accounts = new FakeAccounts();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final Map<String, AttemptState> attempts = new HashMap<>();
    private final List<String> hashed = new ArrayList<>();
    private VerifyEmail verifyEmail;
    private ResendVerification resend;

    @BeforeEach
    void setUp() {
        verifyEmail = new VerifyEmail(tokens, accounts, outbox, clock);
        AttemptCounters counters = (key, window, now) -> attempts.merge(
                key, new AttemptState(1, now), (old, ignored) -> new AttemptState(old.count() + 1, old.windowStart()));
        PasswordHasher hasher = raw -> {
            hashed.add(raw);
            return "hash";
        };
        var reissuer = new VerificationReissuer(tokens, outbox, clock, PUBLIC_URL + "/");
        resend = new ResendVerification(accounts, counters, hasher, reissuer, clock);
    }

    private UUID pendingAccount(String email) {
        var id = UUID.randomUUID();
        accounts.statuses.put(id, AccountStatus.PENDING_VERIFICATION);
        accounts.emails.put(email, id);
        return id;
    }

    private String issueToken(UUID userId, Duration lifetime) {
        var issued = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, userId, null, clock.instant(), lifetime);
        tokens.save(issued.token());
        return issued.raw();
    }

    // verify

    @Test
    void verify_validToken_activatesTheAccountAndPublishesTheStatusChange() {
        var id = pendingAccount("bob@example.com");
        var raw = issueToken(id, Duration.ofHours(24));

        verifyEmail.verify(raw);

        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.ACTIVE);
        assertThat(accounts.verifiedAt.get(id)).isEqualTo(NOW);
        var event = ArgumentCaptor.forClass(UserChanged.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), event.capture());
        assertThat(event.getValue()).isEqualTo(new UserChanged(id, List.of("status")));
    }

    @Test
    void verify_sameTokenTwice_secondIsTokenInvalid() {
        var id = pendingAccount("bob@example.com");
        var raw = issueToken(id, Duration.ofHours(24));
        verifyEmail.verify(raw);

        assertTokenInvalid(raw);
        verify(outbox).publish(any(), any(), anyInt(), any()); // only the first call published
    }

    @Test
    void verify_expiredToken_isTokenInvalidAndChangesNothing() {
        var id = pendingAccount("bob@example.com");
        var raw = issueToken(id, Duration.ofHours(24));
        clock.set(NOW.plus(Duration.ofHours(24)));

        assertTokenInvalid(raw);
        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        verifyNoInteractions(outbox);
    }

    @Test
    void verify_unknownToken_isTokenInvalid() {
        assertTokenInvalid("not-a-token");
    }

    @Test
    void verify_tokenOfAnotherPurpose_isTokenInvalid() {
        var id = pendingAccount("bob@example.com");
        var issued = OneTimeToken.issue(TokenPurpose.RESET_PASSWORD, id, null, NOW, Duration.ofHours(1));
        tokens.save(issued.token());

        assertTokenInvalid(issued.raw());
    }

    @Test
    void verify_alreadyActiveAccount_setsTheTimestampButPublishesNothing() {
        var id = UUID.randomUUID();
        accounts.statuses.put(id, AccountStatus.DELETION_SCHEDULED);
        var raw = issueToken(id, Duration.ofHours(1));

        verifyEmail.verify(raw);

        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.DELETION_SCHEDULED);
        assertThat(accounts.verifiedAt).containsKey(id);
        verify(outbox, never()).publish(any(), any(), anyInt(), any());
    }

    @Test
    void verify_deletedAccount_isTokenInvalid() {
        var id = UUID.randomUUID(); // no live status row
        var raw = issueToken(id, Duration.ofHours(1));

        assertTokenInvalid(raw);
    }

    @Test
    void afterEmailVerified_onlyAPendingAccountBecomesActive() {
        assertThat(AccountStatus.PENDING_VERIFICATION.afterEmailVerified()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(AccountStatus.ACTIVE.afterEmailVerified()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(AccountStatus.DELETION_SCHEDULED.afterEmailVerified()).isEqualTo(AccountStatus.DELETION_SCHEDULED);
        assertThat(AccountStatus.DELETED.afterEmailVerified()).isEqualTo(AccountStatus.DELETED);
    }

    // resend

    @Test
    void resend_pendingAccount_expiresOldLinkAndSendsANewOne() {
        var id = pendingAccount("bob@example.com");
        var oldRaw = issueToken(id, Duration.ofHours(24));

        resend.resend(" Bob@Example.com ");

        var event = ArgumentCaptor.forClass(VerificationRequested.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.verification-requested"), eq(1), event.capture());
        var requested = event.getValue();
        assertThat(requested.userId()).isEqualTo(id);
        assertThat(requested.email()).isEqualTo("bob@example.com");
        assertThat(requested.displayName()).isEqualTo("Name of bob@example.com");
        assertThat(requested.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        var prefix = PUBLIC_URL + "/verify-email#token=";
        assertThat(requested.link()).startsWith(prefix);
        var newRaw = requested.link().substring(prefix.length());
        assertThat(hashed).isEmpty();

        assertTokenInvalid(oldRaw);
        verifyEmail.verify(newRaw);
        assertThat(accounts.statuses.get(id)).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void resend_unknownEmail_sendsNothingAndSpendsOneBcryptCheck() {
        resend.resend("nobody@example.com");

        verifyNoInteractions(outbox);
        assertThat(hashed).hasSize(1);
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void resend_alreadyVerifiedAccount_sendsNothing() {
        var id = UUID.randomUUID();
        accounts.statuses.put(id, AccountStatus.ACTIVE);
        accounts.emails.put("done@example.com", id);

        resend.resend("done@example.com");

        verifyNoInteractions(outbox);
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void resend_fourthRequestInTheHour_sendsNothing() {
        pendingAccount("bob@example.com");

        for (var i = 0; i < 5; i++) {
            resend.resend("bob@example.com");
        }

        verify(outbox, org.mockito.Mockito.times(3)).publishSensitive(any(), any(), anyInt(), any());
        assertThat(tokens.tokens).hasSize(3);
    }

    @Test
    void resend_otherAccount_hasItsOwnCounter() {
        pendingAccount("a@example.com");
        pendingAccount("b@example.com");
        for (var i = 0; i < 3; i++) {
            resend.resend("a@example.com");
        }

        resend.resend("b@example.com");

        verify(outbox, org.mockito.Mockito.times(4)).publishSensitive(any(), any(), anyInt(), any());
    }

    @Test
    void resend_invalidAddress_isValidationFailed() {
        assertThatThrownBy(() -> resend.resend("not-an-email"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(outbox);
    }

    private void assertTokenInvalid(String raw) {
        assertThatThrownBy(() -> verifyEmail.verify(raw))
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

    private static final class FakeAccounts implements VerificationAccounts {
        final Map<UUID, AccountStatus> statuses = new HashMap<>();
        final Map<String, UUID> emails = new HashMap<>();
        final Map<UUID, Instant> verifiedAt = new HashMap<>();

        @Override
        public Optional<PendingAccount> findPendingByEmail(EmailAddress email) {
            var id = emails.get(email.value());
            if (id == null || statuses.get(id) != AccountStatus.PENDING_VERIFICATION) {
                return Optional.empty();
            }
            return Optional.of(new PendingAccount(id, "Name of " + email.value()));
        }

        @Override
        public Optional<AccountStatus> lockLiveStatus(UUID id) {
            return Optional.ofNullable(statuses.get(id));
        }

        @Override
        public void markVerified(UUID id, AccountStatus status, Instant now) {
            statuses.put(id, status);
            verifiedAt.putIfAbsent(id, now);
        }
    }
}
