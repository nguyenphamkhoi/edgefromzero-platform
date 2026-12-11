package com.edgefromzero.identity.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.RegistrationEvents.RegistrationRepeated;
import com.edgefromzero.identity.account.application.RegistrationEvents.UserRegistered;
import com.edgefromzero.identity.account.application.RegistrationEvents.VerificationRequested;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.CommonPasswords;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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

class RegisterAccountTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final String PUBLIC_URL = "https://beta.example.test";
    private static final String IP = "203.0.113.7";

    private final Map<String, AttemptState> attempts = new HashMap<>();
    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeOneTimeTokens fakeTokens = new FakeOneTimeTokens();
    private final List<OneTimeToken> savedTokens = fakeTokens.tokens;
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final CaptchaVerifier captcha = mock(CaptchaVerifier.class);
    private final List<String> hashed = new ArrayList<>();
    private final FakeSiteSettings siteSettings = new FakeSiteSettings();
    private RegisterAccount service;

    @BeforeEach
    void setUp() {
        AttemptCounters counters = (key, window, now) -> attempts.merge(
                key, new AttemptState(1, now), (old, ignored) -> new AttemptState(old.count() + 1, old.windowStart()));
        OneTimeTokenStore tokens = fakeTokens;
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var registrar = new AccountRegistrar(accounts, tokens, outbox, clock, PUBLIC_URL + "/");
        PasswordHasher hasher = raw -> {
            hashed.add(raw);
            return "hash-of-" + raw;
        };
        org.mockito.Mockito.when(captcha.verify(any(), any())).thenReturn(true);
        service = new RegisterAccount(
                counters, captcha, new PasswordPolicy(CommonPasswords.load()), hasher, registrar, siteSettings, clock);
    }

    private static RegisterCommand command(String email, String handle) {
        return new RegisterCommand(email, "correct horse battery", "  Bob Builder ", handle, null, null);
    }

    @Test
    void register_newEmail_storesAccountTokenAndEvents() {
        service.register(command("  Bob@Example.COM ", "bob_1"), IP);

        var account = accounts.inserted.get(0);
        assertThat(account.email().value()).isEqualTo("bob@example.com");
        assertThat(account.displayName().value()).isEqualTo("Bob Builder");
        assertThat(account.status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(account.roles()).containsExactly(Role.MEMBER);
        assertThat(account.trustLevel()).isZero();
        assertThat(account.createdAt()).isEqualTo(NOW);
        assertThat(accounts.hashes).containsValue("hash-of-correct horse battery");

        var token = savedTokens.get(0);
        assertThat(token.purpose()).isEqualTo(TokenPurpose.VERIFY_EMAIL);
        assertThat(token.userId()).isEqualTo(account.id());
        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));

        var registered = ArgumentCaptor.forClass(UserRegistered.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.registered"), eq(1), registered.capture());
        assertThat(registered.getValue()).isEqualTo(new UserRegistered(account.id(), "bob_1"));

        var requested = ArgumentCaptor.forClass(VerificationRequested.class);
        verify(outbox)
                .publishSensitive(
                        eq("identity"), eq("identity.user.verification-requested"), eq(1), requested.capture());
        var event = requested.getValue();
        assertThat(event.userId()).isEqualTo(account.id());
        assertThat(event.email()).isEqualTo("bob@example.com");
        assertThat(event.displayName()).isEqualTo("Bob Builder");
        assertThat(event.expiresAt()).isEqualTo(token.expiresAt());
        var raw = event.link().substring((PUBLIC_URL + "/verify-email#token=").length());
        assertThat(event.link()).startsWith(PUBLIC_URL + "/verify-email#token=");
        assertThat(OneTimeToken.hash(raw)).isEqualTo(token.tokenHash());
        assertThat(event.toString()).doesNotContain("bob@example.com").doesNotContain(raw);
    }

    @Test
    void register_existingEmail_createsNothingHashesOnceAndPublishesRepeated() {
        var existingId = UUID.randomUUID();
        accounts.existing.put("bob@example.com", new AccountStore.ExistingAccount(existingId, "Old Bob"));

        service.register(command("BOB@example.com", "bob_2"), IP);

        assertThat(accounts.inserted).isEmpty();
        assertThat(savedTokens).isEmpty();
        assertThat(hashed).hasSize(1);
        var repeated = ArgumentCaptor.forClass(RegistrationRepeated.class);
        verify(outbox)
                .publishSensitive(eq("identity"), eq("identity.user.registration-repeated"), eq(1), repeated.capture());
        assertThat(repeated.getValue()).isEqualTo(new RegistrationRepeated(existingId, "bob@example.com", "Old Bob"));
        verify(outbox, never()).publish(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void register_registrationClosed_isRefusedBeforeTheCounterAndStoresNothing() {
        siteSettings.set(SiteSettingKeys.REGISTRATION_OPEN, false);

        assertThatThrownBy(() -> service.register(command("new@example.com", "bob_9"), IP))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.REGISTRATION_CLOSED));
        assertThat(attempts).isEmpty();
        assertThat(hashed).isEmpty();
        assertThat(accounts.inserted).isEmpty();
        verifyNoInteractions(captcha, outbox);
    }

    @Test
    void register_newEmail_hashesThePasswordOnce() {
        service.register(command("new@example.com", "bob_3"), IP);

        assertThat(hashed).hasSize(1);
    }

    @Test
    void register_emailTakenByAConcurrentRequest_takesTheRepeatedPath() {
        accounts.conflictOnInsert = AccountConflictException.Field.EMAIL;
        accounts.existingAfterConflict = new AccountStore.ExistingAccount(UUID.randomUUID(), "Winner");

        service.register(command("race@example.com", "bob_4"), IP);

        verify(outbox).publishSensitive(eq("identity"), eq("identity.user.registration-repeated"), eq(1), any());
        verify(outbox, never())
                .publishSensitive(eq("identity"), eq("identity.user.verification-requested"), eq(1), any());
    }

    @Test
    void register_handleTaken_isHandleTaken() {
        accounts.conflictOnInsert = AccountConflictException.Field.HANDLE;

        assertThatThrownBy(() -> service.register(command("a@example.com", "taken_1"), IP))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(IdentityErrorCode.HANDLE_TAKEN));
    }

    @Test
    void register_honeypotFilled_answersWithoutStoringOrSending() {
        var bot = new RegisterCommand("a@example.com", "correct horse battery", "Bot", "bot_1", "http://spam", null);

        service.register(bot, IP);

        assertThat(accounts.inserted).isEmpty();
        assertThat(hashed).isEmpty();
        verifyNoInteractions(outbox);
    }

    @Test
    void register_sixthAttemptInTheWindow_isRateLimitedWithRetryAfter() {
        for (var i = 0; i < 5; i++) {
            service.register(command("user" + i + "@example.com", "user_" + i), IP);
        }

        assertThatThrownBy(() -> service.register(command("user9@example.com", "user_9"), IP))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo(CommonErrorCode.RATE_LIMITED);
                    assertThat(e.retryAfterSeconds()).isEqualTo(3600);
                });
        assertThat(accounts.inserted).hasSize(5);
    }

    @Test
    void register_invalidRequest_stillCountsTheAttemptBeforeAnyCheck() {
        for (var i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.register(command("not-an-email", "bob_5"), IP))
                    .isInstanceOf(BusinessException.class);
        }

        assertThatThrownBy(() -> service.register(command("ok@example.com", "bob_5"), IP))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void register_otherIp_hasItsOwnCounter() {
        for (var i = 0; i < 5; i++) {
            service.register(command("user" + i + "@example.com", "user_" + i), IP);
        }

        service.register(command("other@example.com", "other_1"), "198.51.100.9");

        assertThat(accounts.inserted).hasSize(6);
    }

    @Test
    void register_captchaRefused_isValidationFailed() {
        org.mockito.Mockito.when(captcha.verify(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.register(command("a@example.com", "bob_6"), IP))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThat(accounts.inserted).isEmpty();
    }

    @Test
    void register_rejectedValues_areAnsweredWithTheirCodes() {
        assertCode(command("a@example.com", "Bob"), "HANDLE_INVALID");
        assertCode(command("a@example.com", "admin"), "HANDLE_RESERVED");
        assertCode(command("nope", "bob_7"), "VALIDATION_FAILED");
        assertCode(new RegisterCommand("a@example.com", "1234567890", "Bob", "bob_7", null, null), "PASSWORD_TOO_WEAK");
        assertCode(new RegisterCommand("a@example.com", "short", "Bob", "bob_7", null, null), "PASSWORD_TOO_WEAK");
        assertCode(
                new RegisterCommand("a@example.com", "x".repeat(129), "Bob", "bob_7", null, null), "VALIDATION_FAILED");
        assertCode(
                new RegisterCommand("a@example.com", "correct horse battery", " ", "bob_7", null, null),
                "VALIDATION_FAILED");
        assertThat(hashed).isEmpty();
    }

    @Test
    void command_toString_hidesEveryValue() {
        assertThat(command("bob@example.com", "bob_1").toString()).doesNotContain("bob@example.com", "correct horse");
    }

    private void assertCode(RegisterCommand command, String code) {
        assertThatThrownBy(() -> service.register(command, "192.0.2." + Math.abs(command.hashCode() % 250)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode().code()).isEqualTo(code));
    }

    /** In-memory account store; a field makes the next insert lose a race. */
    private static final class FakeAccounts implements AccountStore {
        final List<Account> inserted = new ArrayList<>();
        final Map<UUID, String> hashes = new HashMap<>();
        final Map<String, ExistingAccount> existing = new HashMap<>();
        AccountConflictException.Field conflictOnInsert;
        ExistingAccount existingAfterConflict;
        private boolean raceLost;

        @Override
        public Optional<ExistingAccount> findLiveByEmail(EmailAddress email) {
            if (raceLost && existingAfterConflict != null) {
                return Optional.of(existingAfterConflict);
            }
            return Optional.ofNullable(existing.get(email.value()));
        }

        @Override
        public void insert(Account account, String passwordHash) {
            if (conflictOnInsert != null) {
                raceLost = true;
                throw new AccountConflictException(conflictOnInsert, new RuntimeException("duplicate"));
            }
            inserted.add(account);
            hashes.put(account.id(), passwordHash);
        }
    }
}
