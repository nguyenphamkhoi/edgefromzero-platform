package com.edgefromzero.identity.accountchange.application;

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
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.CommonPasswords;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.accountchange.application.AccountChangeEvents.EmailChangeRequested;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.application.RoleChangeEvents.UserChanged;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AccountChangeTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final String PUBLIC_URL = "https://beta.example.test";
    private static final String OLD_PASSWORD = "the-current-passphrase";
    private static final String NEW_PASSWORD = "a-long-new-passphrase";

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeOneTimeTokens tokens = new FakeOneTimeTokens();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
    private final AttemptCounterReset reset = mock(AttemptCounterReset.class);
    private final Map<String, AttemptState> attempts = new HashMap<>();
    private ChangePassword changePassword;
    private RequestEmailChange requestEmailChange;
    private ConfirmEmailChange confirmEmailChange;
    private UUID me;

    @BeforeEach
    void setUp() {
        AttemptCounters counters = (key, window, now) -> attempts.merge(
                key, new AttemptState(1, now), (old, ignored) -> new AttemptState(old.count() + 1, old.windowStart()));
        PasswordHasher hasher = raw -> "hash-of-" + raw;
        var gate =
                new CurrentPasswordGate(accounts, counters, reset, (raw, hash) -> hash.equals("hash-of-" + raw), clock);
        var writer = new ChangePassword.Writer(accounts, sessions, audit, clock);
        changePassword = new ChangePassword(new PasswordPolicy(CommonPasswords.load()), gate, hasher, writer);
        var issuer =
                new RequestEmailChange.Issuer(accounts, tokens, outbox, new ObjectMapper(), clock, PUBLIC_URL + "/");
        requestEmailChange = new RequestEmailChange(gate, issuer);
        confirmEmailChange =
                new ConfirmEmailChange(tokens, accounts, accounts, outbox, audit, new ObjectMapper(), clock);
        me = account("me@example.com", AccountStatus.ACTIVE, "hash-of-" + OLD_PASSWORD);
    }

    private UUID account(String email, AccountStatus status, String hash) {
        var id = UUID.randomUUID();
        accounts.rows.put(id, new ChangeAccounts.Subject(id, email, "handle", "Ada", status, hash));
        return id;
    }

    // password

    @Test
    void change_rightCurrentPassword_storesTheHashRevokesOtherSessionsAuditsAndGivesTheAttemptBack() {
        var sid = UUID.randomUUID();
        when(sessions.revokeOtherSessions(eq(me), eq(sid), any())).thenReturn(2);

        changePassword.change(me, sid, OLD_PASSWORD, NEW_PASSWORD, "10.0.0.1");

        assertThat(accounts.rows.get(me).passwordHash()).isEqualTo("hash-of-" + NEW_PASSWORD);
        verify(sessions).revokeOtherSessions(me, sid, NOW);
        verify(reset).release(AttemptKeys.passwordByAccount(me));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.password-changed");
        assertThat(entry.getValue().after()).isEqualTo(Map.of("revokedSessions", 2));
    }

    @Test
    void change_wrongCurrentPassword_isRefusedAndChangesNothing() {
        assertThatThrownBy(() -> changePassword.change(me, UUID.randomUUID(), "wrong", NEW_PASSWORD, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.CURRENT_PASSWORD_INVALID));

        assertThat(accounts.rows.get(me).passwordHash()).isEqualTo("hash-of-" + OLD_PASSWORD);
        verifyNoInteractions(sessions, audit);
    }

    @Test
    void change_weakNewPassword_isRefusedBeforeAnAttemptIsCounted() {
        assertThatThrownBy(() -> changePassword.change(me, UUID.randomUUID(), OLD_PASSWORD, "short", "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.PASSWORD_TOO_WEAK));

        assertThat(attempts).isEmpty();
    }

    @Test
    void change_noPasswordYet_isPasswordNotSet() {
        var oauth = account("oauth@example.com", AccountStatus.ACTIVE, null);

        assertThatThrownBy(() -> changePassword.change(oauth, UUID.randomUUID(), "x", NEW_PASSWORD, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.PASSWORD_NOT_SET));
    }

    @Test
    void change_sixthWrongAttemptInTheWindow_isRateLimitedBeforeTheCheck() {
        for (var i = 0; i < 5; i++) {
            assertThatThrownBy(() -> changePassword.change(me, UUID.randomUUID(), "wrong", NEW_PASSWORD, "ip"))
                    .isInstanceOf(BusinessException.class);
        }

        assertThatThrownBy(() -> changePassword.change(me, UUID.randomUUID(), OLD_PASSWORD, NEW_PASSWORD, "ip"))
                .isInstanceOf(RateLimitedException.class);
        assertThat(accounts.rows.get(me).passwordHash()).isEqualTo("hash-of-" + OLD_PASSWORD);
    }

    @Test
    void change_deletedAccount_isUnauthenticated() {
        assertThatThrownBy(() -> changePassword.change(UUID.randomUUID(), UUID.randomUUID(), "x", NEW_PASSWORD, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.UNAUTHENTICATED));
    }

    // email change request

    @Test
    void request_freeAddress_expiresOldLinksAndPublishesASensitiveEventWithTheFragmentLink() {
        requestEmailChange.request(me, " New@Example.com ", OLD_PASSWORD);
        requestEmailChange.request(me, "new@example.com", OLD_PASSWORD);

        var event = ArgumentCaptor.forClass(EmailChangeRequested.class);
        verify(outbox, org.mockito.Mockito.times(2))
                .publishSensitive(eq("identity"), eq("identity.user.email-change-requested"), eq(1), event.capture());
        var requested = event.getValue();
        assertThat(requested.oldEmail()).isEqualTo("me@example.com");
        assertThat(requested.newEmail()).isEqualTo("new@example.com");
        assertThat(requested.expiresAt()).isEqualTo(NOW.plusSeconds(24 * 3600));
        assertThat(requested.link()).startsWith(PUBLIC_URL + "/confirm-email-change#token=");
        assertThat(requested.toString()).doesNotContain("example.com").doesNotContain("token=");
        assertThat(tokens.tokens).hasSize(2);
        assertThat(tokens.tokens.get(0).purpose()).isEqualTo(TokenPurpose.CHANGE_EMAIL);
        assertThat(tokens.tokens.get(0).usedAt()).isNull();
        assertThat(tokens.tokens.get(0).expiresAt()).isEqualTo(NOW); // the first link was expired by the second request
        assertThat(tokens.tokens.get(1).dataJson()).isEqualTo("{\"newEmail\":\"new@example.com\"}");
    }

    @Test
    void request_addressOfAnotherAccount_makesNoTokenAndPublishesTheRepeatedEventToThatAccount() {
        var other = account("taken@example.com", AccountStatus.ACTIVE, "h");

        requestEmailChange.request(me, "taken@example.com", OLD_PASSWORD);

        assertThat(tokens.tokens).isEmpty();
        verify(outbox).publishSensitive(eq("identity"), eq("identity.user.registration-repeated"), eq(1), any());
        verify(outbox, never())
                .publishSensitive(eq("identity"), eq("identity.user.email-change-requested"), eq(1), any());
        assertThat(accounts.rows).containsKey(other);
    }

    @Test
    void request_sameAddress_isEmailUnchanged() {
        assertThatThrownBy(() -> requestEmailChange.request(me, "ME@example.com", OLD_PASSWORD))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.EMAIL_UNCHANGED));
    }

    @Test
    void request_invalidAddress_isValidationFailedAndCountsNothing() {
        assertThatThrownBy(() -> requestEmailChange.request(me, "nope", OLD_PASSWORD))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThat(attempts).isEmpty();
    }

    @Test
    void request_wrongPassword_isRefusedAndWritesNothing() {
        assertThatThrownBy(() -> requestEmailChange.request(me, "new@example.com", "wrong"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.CURRENT_PASSWORD_INVALID));
        verifyNoInteractions(outbox);
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void request_noPasswordYet_isPasswordNotSet() {
        var oauth = account("oauth@example.com", AccountStatus.ACTIVE, null);

        assertThatThrownBy(() -> requestEmailChange.request(oauth, "new@example.com", "x"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.PASSWORD_NOT_SET));
    }

    @Test
    void request_sixthWrongAttempt_isRateLimited() {
        for (var i = 0; i < 5; i++) {
            assertThatThrownBy(() -> requestEmailChange.request(me, "new@example.com", "wrong"))
                    .isInstanceOf(BusinessException.class);
        }

        assertThatThrownBy(() -> requestEmailChange.request(me, "new@example.com", OLD_PASSWORD))
                .isInstanceOf(RateLimitedException.class);
    }

    // confirm

    private String requestedToken(String newEmail) {
        requestEmailChange.request(me, newEmail, OLD_PASSWORD);
        var event = ArgumentCaptor.forClass(EmailChangeRequested.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.email-change-requested"), eq(1), event.capture());
        var link = event.getValue().link();
        return link.substring(link.indexOf("#token=") + "#token=".length());
    }

    @Test
    void confirm_validToken_switchesTheAddressVerifiesItPublishesChangedAndAuditsWithoutAddress() {
        var raw = requestedToken("new@example.com");

        confirmEmailChange.confirm(raw, "10.0.0.1");

        assertThat(accounts.rows.get(me).email()).isEqualTo("new@example.com");
        var changed = ArgumentCaptor.forClass(UserChanged.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), changed.capture());
        assertThat(changed.getValue().changed()).isEqualTo(List.of("email"));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.email-changed");
        assertThat(entry.getValue().before()).isNull();
        assertThat(entry.getValue().toString()).doesNotContain("example.com");
    }

    @Test
    void confirm_pendingAccount_becomesActive() {
        var pending = account("p@example.com", AccountStatus.PENDING_VERIFICATION, "hash-of-" + OLD_PASSWORD);
        requestEmailChange.request(pending, "q@example.com", OLD_PASSWORD);
        var event = ArgumentCaptor.forClass(EmailChangeRequested.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.email-change-requested"), eq(1), event.capture());
        var link = event.getValue().link();

        confirmEmailChange.confirm(link.substring(link.indexOf("#token=") + 7), "ip");

        assertThat(accounts.rows.get(pending).status()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void confirm_sameTokenTwice_secondIsTokenInvalid() {
        var raw = requestedToken("new@example.com");
        confirmEmailChange.confirm(raw, "ip");

        assertThatThrownBy(() -> confirmEmailChange.confirm(raw, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    @Test
    void confirm_unknownToken_isTokenInvalid() {
        assertThatThrownBy(() -> confirmEmailChange.confirm("nope", "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.TOKEN_INVALID));
    }

    @Test
    void confirm_addressTakenMeanwhile_isEmailTaken() {
        var raw = requestedToken("new@example.com");
        account("new@example.com", AccountStatus.ACTIVE, "h");

        assertThatThrownBy(() -> confirmEmailChange.confirm(raw, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.EMAIL_TAKEN));
        assertThat(accounts.rows.get(me).email()).isEqualTo("me@example.com");
    }

    @Test
    void confirm_uniqueIndexDecidesTheRace_isEmailTaken() {
        var raw = requestedToken("new@example.com");
        accounts.conflictOnChange = true;

        assertThatThrownBy(() -> confirmEmailChange.confirm(raw, "ip"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.EMAIL_TAKEN));
    }

    /** In-memory accounts for both ports. */
    private static final class FakeAccounts implements ChangeAccounts, AccountStore {

        final Map<UUID, Subject> rows = new HashMap<>();
        boolean conflictOnChange;

        @Override
        public Optional<Subject> findLive(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public Optional<Subject> lockLive(UUID id) {
            return findLive(id);
        }

        @Override
        public void replacePasswordHash(UUID id, String passwordHash, Instant now) {
            var s = rows.get(id);
            rows.put(id, new Subject(s.id(), s.email(), s.handle(), s.displayName(), s.status(), passwordHash));
        }

        @Override
        public void changeEmail(UUID id, String email, AccountStatus status, Instant now) {
            if (conflictOnChange) {
                throw new AccountConflictException(AccountConflictException.Field.EMAIL, new RuntimeException("dup"));
            }
            var s = rows.get(id);
            rows.put(id, new Subject(s.id(), email, s.handle(), s.displayName(), status, s.passwordHash()));
        }

        @Override
        public Optional<ExistingAccount> findLiveByEmail(EmailAddress email) {
            return rows.values().stream()
                    .filter(s -> s.email().equals(email.value()))
                    .findFirst()
                    .map(s -> new ExistingAccount(s.id(), s.displayName()));
        }

        @Override
        public void insert(Account account, String passwordHash) {
            throw new UnsupportedOperationException();
        }
    }
}
