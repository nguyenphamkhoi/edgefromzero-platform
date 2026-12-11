package com.edgefromzero.identity.totp.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.accountchange.application.ChangeAccounts;
import com.edgefromzero.identity.accountchange.application.CurrentPasswordGate;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.totp.FakeTotpStore;
import com.edgefromzero.identity.totp.domain.Base32;
import com.edgefromzero.identity.totp.domain.Totp;
import com.edgefromzero.identity.totp.infrastructure.AesGcmSecretCipher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** IDN-09 application rules without Spring or a database. */
class TwoFactorTest {

    static final String PASSWORD = "the-current-passphrase";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:10Z"));
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4);
    private final FakeTotpStore store = new FakeTotpStore();
    private final FakeCounters counters = new FakeCounters();
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AesGcmSecretCipher cipher = new AesGcmSecretCipher(new byte[32]);
    private final UUID ann = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();
    private final Map<UUID, String> passwordHashes = new HashMap<>();
    private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
    private TwoFactor twoFactor;
    private CodeChecker checker;

    @BeforeEach
    void setUp() {
        PasswordHasher hasher = bcrypt::encode;
        PasswordVerifier verifier = bcrypt::matches;
        checker = new CodeChecker(store, cipher, verifier);
        twoFactor = new TwoFactor(
                store,
                cipher,
                new TotpAttempts(counters, counters),
                checker,
                new TotpChanges(store, sessions, audit, clock),
                hasher,
                reauth(store, clock, counters, passwordHashes),
                clock);
        store.addMember(ann, "ann", false);
        passwordHashes.put(ann, "hash-of-" + PASSWORD);
        store.sessionCreatedAt.put(session, clock.instant());
    }

    /** The proof setup asks for, on in-memory parts: a password per account ({@code null} = none), session ages. */
    static TotpReauth reauth(
            FakeTotpStore store, MutableClock clock, FakeCounters counters, Map<UUID, String> passwordHashes) {
        var accounts = new ChangeAccounts() {
            @Override
            public Optional<Subject> findLive(UUID id) {
                return passwordHashes.containsKey(id)
                        ? Optional.of(new Subject(
                                id, "ann@example.test", "ann", "Ann", AccountStatus.ACTIVE, passwordHashes.get(id)))
                        : Optional.empty();
            }

            @Override
            public Optional<Subject> lockLive(UUID id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void replacePasswordHash(UUID id, String passwordHash, Instant now) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void changeEmail(UUID id, String email, AccountStatus status, Instant now) {
                throw new UnsupportedOperationException();
            }
        };
        var gate = new CurrentPasswordGate(
                accounts, counters, counters, (raw, hash) -> hash.equals("hash-of-" + raw), clock);
        return new TotpReauth(accounts, gate, store, clock, Duration.ofMinutes(10));
    }

    private byte[] setUpSecret() {
        var setup = twoFactor.setup(ann, session, PASSWORD);
        return Base32.decode(setup.secret());
    }

    private String codeNow(byte[] secret) {
        return Totp.code(secret, Totp.stepAt(clock.instant()));
    }

    private List<String> enable() {
        var secret = setUpSecret();
        return twoFactor.confirm(ann, session, codeNow(secret), "203.0.113.7");
    }

    private static BusinessException refusal(Runnable call) {
        try {
            call.run();
        } catch (BusinessException e) {
            return e;
        }
        throw new AssertionError("expected a BusinessException");
    }

    @Test
    void setup_newSecretIsEncryptedAtRestAndTheLinkNamesTheHandle() {
        var setup = twoFactor.setup(ann, session, PASSWORD);

        assertThat(setup.secret()).hasSize(32);
        assertThat(setup.otpauthUrl()).startsWith("otpauth://totp/EdgeFromZero:ann?secret=" + setup.secret());
        assertThat(setup.toString()).doesNotContain(setup.secret());
        var stored = store.findFactor(ann).orElseThrow();
        assertThat(stored.confirmed()).isFalse();
        assertThat(cipher.decrypt(stored.secretEncrypted())).isEqualTo(Base32.decode(setup.secret()));
    }

    @Test
    void setup_pendingFactor_isReplacedByANewSecret() {
        var first = twoFactor.setup(ann, session, PASSWORD);
        var second = twoFactor.setup(ann, session, PASSWORD);

        assertThat(second.secret()).isNotEqualTo(first.secret());
    }

    @Test
    void setup_alreadyEnabled_isAConflict() {
        enable();

        assertThat(refusal(() -> twoFactor.setup(ann, session, PASSWORD)).errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_ALREADY_ENABLED);
    }

    @Test
    void setup_wrongOrMissingPassword_isRefusedAndStartsNothing() {
        assertThat(refusal(() -> twoFactor.setup(ann, session, "wrong")).errorCode())
                .isEqualTo(IdentityErrorCode.CURRENT_PASSWORD_INVALID);
        assertThat(refusal(() -> twoFactor.setup(ann, session, null)).errorCode())
                .isEqualTo(IdentityErrorCode.CURRENT_PASSWORD_INVALID);

        assertThat(store.findFactor(ann)).isEmpty();
    }

    @Test
    void setup_accountWithoutPassword_needsASessionYoungerThanTenMinutes() {
        passwordHashes.put(ann, null);

        assertThat(twoFactor.setup(ann, session, null).secret()).hasSize(32);

        clock.advance(Duration.ofMinutes(11));
        assertThat(refusal(() -> twoFactor.setup(ann, session, null)).errorCode())
                .isEqualTo(IdentityErrorCode.RECENT_LOGIN_REQUIRED);
        assertThat(refusal(() -> twoFactor.setup(ann, UUID.randomUUID(), null)).errorCode())
                .isEqualTo(IdentityErrorCode.RECENT_LOGIN_REQUIRED);
        assertThat(refusal(() -> twoFactor.setup(ann, null, null)).errorCode())
                .isEqualTo(IdentityErrorCode.RECENT_LOGIN_REQUIRED);
    }

    @Test
    void confirm_endsEveryOtherSessionAndKeepsTheOneThatEnabledIt() {
        enable();

        verify(sessions).revokeOtherSessions(ann, session, clock.instant());
    }

    @Test
    void setup_unknownAccount_isNotFound() {
        assertThat(refusal(() -> twoFactor.setup(UUID.randomUUID(), session, PASSWORD))
                        .errorCode())
                .isEqualTo(CommonErrorCode.NOT_FOUND);
    }

    @Test
    void confirm_validCode_enablesGivesTenCodesPassesTheSessionAndAudits() {
        var codes = enable();

        assertThat(codes).hasSize(10).doesNotHaveDuplicates();
        assertThat(store.isEnabled(ann)).isTrue();
        assertThat(store.unusedRecoveryCount(ann)).isEqualTo(10);
        assertThat(store.unusedRecoveryHashes(ann)).noneMatch(codes::contains); // BCrypt hashes only
        assertThat(store.passedSessions).containsExactly(session);
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(any(), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.totp-enabled");
        assertThat(entry.getValue().actorId()).isEqualTo(ann);
        assertThat(entry.getValue().after().toString()).doesNotContain(codes.get(0));
    }

    @Test
    void confirm_wrongCode_isInvalidAndLeavesSetupPending() {
        setUpSecret();

        assertThat(refusal(() -> twoFactor.confirm(ann, session, "000000", "ip"))
                        .errorCode())
                .isEqualTo(IdentityErrorCode.MFA_CODE_INVALID);
        assertThat(store.isEnabled(ann)).isFalse();
        verifyNoInteractions(audit);
    }

    @Test
    void confirm_withoutSetup_orAfterEnabling_isNotPending() {
        assertThat(refusal(() -> twoFactor.confirm(ann, session, "123456", "ip"))
                        .errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_NOT_PENDING);
        enable();
        assertThat(refusal(() -> twoFactor.confirm(ann, session, "123456", "ip"))
                        .errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_NOT_PENDING);
    }

    @Test
    void confirm_eleventhGuessInFifteenMinutes_isRateLimitedBeforeTheCheck() {
        var secret = setUpSecret();
        for (var i = 0; i < 10; i++) {
            assertThat(refusal(() -> twoFactor.confirm(ann, session, "000000", "ip"))
                            .errorCode())
                    .isEqualTo(IdentityErrorCode.MFA_CODE_INVALID);
        }

        // even the right code is refused now: the attempt is counted before the check
        assertThatThrownBy(() -> twoFactor.confirm(ann, session, codeNow(secret), "ip"))
                .isInstanceOf(RateLimitedException.class);
        assertThat(store.isEnabled(ann)).isFalse();
    }

    @Test
    void status_reportsEnabledSinceAndCodesLeft() {
        assertThat(twoFactor.status(ann).enabled()).isFalse();
        enable();

        var status = twoFactor.status(ann);

        assertThat(status.enabled()).isTrue();
        assertThat(status.confirmedAt()).isEqualTo(clock.instant());
        assertThat(status.recoveryCodesLeft()).isEqualTo(10);
    }

    @Test
    void disable_validTotpCode_removesFactorAndCodesAndAudits() {
        var secret = Base32.decode(twoFactor.setup(ann, session, PASSWORD).secret());
        twoFactor.confirm(ann, session, codeNow(secret), "ip");
        clock.advance(Duration.ofSeconds(60));

        twoFactor.disable(ann, codeNow(secret), "ip");

        assertThat(store.findFactor(ann)).isEmpty();
        assertThat(store.unusedRecoveryCount(ann)).isZero();
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, org.mockito.Mockito.times(2)).record(any(), entry.capture());
        assertThat(entry.getAllValues())
                .extracting(AuditEntry::action)
                .containsExactly("user.totp-enabled", "user.totp-disabled");
    }

    @Test
    void disable_recoveryCode_works() {
        var codes = enable();

        twoFactor.disable(ann, codes.get(3).toLowerCase(), "ip");

        assertThat(store.isEnabled(ann)).isFalse();
    }

    @Test
    void disable_wrongCode_isInvalid() {
        enable();

        assertThat(refusal(() -> twoFactor.disable(ann, "000000", "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.MFA_CODE_INVALID);
        assertThat(store.isEnabled(ann)).isTrue();
    }

    @Test
    void disable_notEnabled_isAConflict() {
        assertThat(refusal(() -> twoFactor.disable(ann, "000000", "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_NOT_ENABLED);
        twoFactor.setup(ann, session, PASSWORD); // a pending factor is not enabled either
        assertThat(refusal(() -> twoFactor.disable(ann, "000000", "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_NOT_ENABLED);
    }

    @Test
    void disable_staffAccount_isRefused() {
        var codes = enable();
        store.addMember(ann, "ann", true);

        assertThat(refusal(() -> twoFactor.disable(ann, codes.get(0), "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.TOTP_REQUIRED_FOR_STAFF);
        assertThat(store.isEnabled(ann)).isTrue();
    }

    @Test
    void check_totpStepAlreadyUsed_isRefused() {
        var secret = Base32.decode(twoFactor.setup(ann, session, PASSWORD).secret());
        twoFactor.confirm(ann, session, codeNow(secret), "ip"); // uses this step
        clock.advance(Duration.ofSeconds(30));

        assertThat(checker.check(ann, Totp.code(secret, Totp.stepAt(clock.instant()) - 1), clock.instant()))
                .isEmpty(); // the confirm step again, still inside the window
        assertThat(checker.check(ann, codeNow(secret), clock.instant())).hasValue(CodeChecker.Accepted.TOTP);
        assertThat(checker.check(ann, codeNow(secret), clock.instant())).isEmpty();
    }

    @Test
    void check_recoveryCode_worksOnce() {
        var codes = enable();

        assertThat(checker.check(ann, codes.get(0), clock.instant())).hasValue(CodeChecker.Accepted.RECOVERY);
        assertThat(checker.check(ann, codes.get(0), clock.instant())).isEmpty();
        assertThat(checker.check(ann, codes.get(1), clock.instant())).hasValue(CodeChecker.Accepted.RECOVERY);
        assertThat(twoFactor.status(ann).recoveryCodesLeft()).isEqualTo(8);
    }

    @Test
    void check_sameTotpCodeFromManyThreads_isAcceptedOnce() throws Exception {
        var secret = Base32.decode(twoFactor.setup(ann, session, PASSWORD).secret());
        twoFactor.confirm(ann, session, codeNow(secret), "ip");
        clock.advance(Duration.ofSeconds(60));
        var code = codeNow(secret);

        assertThat(raceAccepted(code)).isEqualTo(1);
    }

    @Test
    void check_sameRecoveryCodeFromManyThreads_isAcceptedOnce() throws Exception {
        var codes = enable();

        assertThat(raceAccepted(codes.get(2))).isEqualTo(1);
    }

    private int raceAccepted(String code) throws Exception {
        var threads = 8;
        var pool = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        var accepted = new AtomicInteger();
        var futures = new ArrayList<java.util.concurrent.Future<?>>();
        for (var i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                if (checker.check(ann, code, clock.instant()).isPresent()) {
                    accepted.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (var future : futures) {
            future.get();
        }
        pool.shutdown();
        return accepted.get();
    }

    static final class FakeCounters implements AttemptCounters, AttemptCounterReset {
        final Map<String, AttemptState> counts = new HashMap<>();

        @Override
        public synchronized AttemptState hit(String key, Duration window, Instant now) {
            var old = counts.get(key);
            var next = old == null || !old.windowStart().isAfter(now.minus(window))
                    ? new AttemptState(1, now)
                    : new AttemptState(old.count() + 1, old.windowStart());
            counts.put(key, next);
            return next;
        }

        @Override
        public synchronized void clear(String key) {
            counts.remove(key);
        }

        @Override
        public synchronized void release(String key) {
            counts.computeIfPresent(key, (k, s) -> new AttemptState(Math.max(0, s.count() - 1), s.windowStart()));
        }
    }
}
