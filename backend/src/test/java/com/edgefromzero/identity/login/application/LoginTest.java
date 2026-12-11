package com.edgefromzero.identity.login.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import com.edgefromzero.identity.deletion.FakeDeletionStore;
import com.edgefromzero.identity.deletion.application.CancelDeletionOnLogin;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.session.application.SessionStarter;
import com.edgefromzero.identity.session.application.SessionStore;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** IDN-03 application rules without Spring or a database: counters, one BCrypt check, claims, session rows, ticket. */
class LoginTest {

    private static final String PASSWORD = "correct horse battery";
    private static final String EMAIL = "Ann@Example.com";
    private static final String UA = "Mozilla/5.0 (test)";
    private static final String IP = "203.0.113.7";

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4);
    private final CountingVerifier verifier = new CountingVerifier(bcrypt);
    private final FakeCounters counters = new FakeCounters();
    private final FakeAccounts accounts = new FakeAccounts();
    private final FakeSessions sessions = new FakeSessions();
    private final FakeOneTimeTokens ticketStore = new FakeOneTimeTokens();
    private final Set<UUID> totpAccounts = new HashSet<>();
    private final Set<UUID> bannedAccounts = new HashSet<>();
    private final FakeDeletionStore deletionStore = new FakeDeletionStore();
    private final UUID annId = UUID.randomUUID();
    private Login login;

    @BeforeEach
    void setUp() {
        PemKeyFiles.generate(dir, "k1");
        var keys = new SigningKeys(
                new InMemoryStore(), new SigningKeySettings(dir, "k1", false, Duration.ofMinutes(15)), clock);
        keys.activateConfiguredKey();
        JWKSource<SecurityContext> source = (selector, context) -> selector.select(new JWKSet(keys.activeKey()));
        var issuer = new AccessTokenIssuer(
                new NimbusJwtEncoder(source), keys, clock, "https://beta.example.test", Duration.ofMinutes(15));
        var starter = new SessionStarter(sessions, issuer, clock);
        PasswordHasher hasher = bcrypt::encode;
        login = new Login(
                accounts,
                counters,
                counters,
                hasher,
                verifier,
                totpAccounts::contains,
                new MfaTickets(ticketStore),
                starter,
                clock,
                (id, now) -> bannedAccounts.contains(id),
                new CancelDeletionOnLogin(deletionStore, mock(AuditRecorder.class)));
        accounts.add("ann@example.com", annId, bcrypt.encode(PASSWORD));
        sessions.subjects.put(annId, new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER), true));
    }

    private Login.Command attempt(String email, String password) {
        return new Login.Command(email, password, UA, IP);
    }

    private Login.Authenticated success() {
        return (Login.Authenticated) login.login(attempt(EMAIL, PASSWORD));
    }

    private BusinessException refusal(Login.Command command) {
        return (BusinessException) catchThrowable(() -> login.login(command));
    }

    private static Throwable catchThrowable(Runnable run) {
        try {
            run.run();
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }

    private static com.nimbusds.jwt.JWTClaimsSet claims(String token) throws ParseException {
        return SignedJWT.parse(token).getJWTClaimsSet();
    }

    @Test
    void login_correctPassword_startsASessionAndIssuesAClaimedToken() throws Exception {
        var result = success().session();

        var claims = claims(result.accessToken());
        assertThat(claims.getSubject()).isEqualTo(annId.toString());
        assertThat(claims.getStringClaim("sid")).isEqualTo(result.sessionId().toString());
        assertThat(claims.getStringListClaim("roles")).containsExactly("MEMBER");
        assertThat(claims.getStringListClaim("perms")).containsExactly("FORUM_PARTICIPATE", "JOURNAL_USE");
        assertThat(claims.getBooleanClaim("mfa")).isFalse();
        assertThat(claims.getStringClaim("handle")).isEqualTo("ann");
        assertThat(claims.getStringClaim("displayName")).isEqualTo("Ann");
        assertThat(result.expiresIn()).isEqualTo(900);
        assertThat(sessions.sessions).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo(result.sessionId());
            assertThat(row.userId()).isEqualTo(annId);
            assertThat(row.userAgent()).isEqualTo(UA);
            assertThat(row.ip()).isEqualTo(IP);
            assertThat(row.mfaPassed()).isFalse();
        });
        assertThat(sessions.lastLogin).containsEntry(annId, clock.instant());
    }

    @Test
    void login_correctPassword_storesOnlyTheHashOfTheRefreshTokenForThirtyDays() {
        var result = success().session();

        assertThat(sessions.refreshTokens).singleElement().satisfies(row -> {
            assertThat(row.hash()).isEqualTo(RefreshTokenSecret.hash(result.refreshToken()));
            assertThat(row.hash()).hasSize(64).isNotEqualTo(result.refreshToken());
            assertThat(row.sessionId()).isEqualTo(result.sessionId());
            assertThat(row.issuedAt()).isEqualTo(clock.instant());
            assertThat(row.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofDays(30)));
        });
        assertThat(result.refreshToken()).hasSize(43); // 256 random bits, base64url
        assertThat(result.toString()).doesNotContain(result.refreshToken()).doesNotContain(result.accessToken());
    }

    @Test
    void login_unverifiedAccount_getsATokenWithoutForumAndJournalPermissions() throws Exception {
        sessions.subjects.put(annId, new SessionStore.Subject("ann", "Ann", Set.of(Role.MEMBER), false));

        var perms = claims(success().session().accessToken()).getStringListClaim("perms");

        assertThat(perms).doesNotContain("FORUM_PARTICIPATE", "JOURNAL_USE").isEmpty();
    }

    @Test
    void login_staffWithoutSecondFactor_getsATokenWithMfaFalseAndNoStaffPermissions() throws Exception {
        sessions.subjects.put(annId, new SessionStore.Subject("ann", "Ann", Set.of(Role.ADMIN, Role.MEMBER), true));

        var claims = claims(success().session().accessToken());

        assertThat(claims.getBooleanClaim("mfa")).isFalse();
        assertThat(claims.getStringListClaim("perms"))
                .contains("FORUM_PARTICIPATE")
                .doesNotContain("ROLE_ASSIGN");
    }

    @Test
    void login_longUserAgent_isCutTo255Characters() {
        login.login(new Login.Command(EMAIL, PASSWORD, "x".repeat(400), IP));

        assertThat(sessions.sessions.get(0).userAgent()).hasSize(255);
    }

    @Test
    void login_unknownEmailWrongPasswordNoCredentialAndDeleted_areTheSameAnswerWithOneBcryptCheckEach() {
        accounts.add("oauth@example.com", UUID.randomUUID(), null); // no credential: not found by the store
        var cases = List.of(
                attempt("nobody@example.com", PASSWORD),
                attempt(EMAIL, "wrong password"),
                attempt("oauth@example.com", PASSWORD),
                attempt("deleted@example.com", PASSWORD));

        var problems = new ArrayList<BusinessException>();
        for (var command : cases) {
            var before = verifier.calls.get();
            problems.add(refusal(command));
            assertThat(verifier.calls.get() - before).isEqualTo(1);
        }

        assertThat(problems).allSatisfy(problem -> {
            assertThat(problem.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
            assertThat(problem.getMessage()).isEqualTo("Email or password is wrong.");
        });
        assertThat(sessions.sessions).isEmpty();
    }

    @Test
    void login_invalidEmailShape_isValidationFailedBeforeAnyCounting() {
        var problem = refusal(attempt("not-an-email", PASSWORD));

        assertThat(problem.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
        assertThat(counters.counts).isEmpty();
        assertThat(verifier.calls).hasValue(0);
    }

    @Test
    void login_sixthWrongAttemptForAnAccount_isRateLimitedWithRetryAfterAndSpendsNoBcrypt() {
        for (var i = 0; i < 5; i++) {
            assertThat(refusal(attempt(EMAIL, "wrong")).errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
        }
        clock.advance(Duration.ofMinutes(5));
        var checks = verifier.calls.get();

        var limited = (RateLimitedException) catchThrowable(() -> login.login(attempt(EMAIL, PASSWORD)));

        assertThat(limited.retryAfterSeconds()).isEqualTo(600); // the window ends 15 minutes after the first attempt
        assertThat(verifier.calls.get()).isEqualTo(checks);
    }

    @Test
    void login_sixthAttemptFromOneIpAcrossAccounts_isRateLimited() {
        for (var i = 0; i < 5; i++) {
            refusal(attempt("user" + i + "@example.com", "wrong"));
        }

        assertThatThrownBy(() -> login.login(attempt("another@example.com", "wrong")))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void login_windowPassed_countsAgain() {
        for (var i = 0; i < 5; i++) {
            refusal(attempt(EMAIL, "wrong"));
        }
        clock.advance(Duration.ofMinutes(16));

        assertThat(login.login(attempt(EMAIL, PASSWORD))).isInstanceOf(Login.Authenticated.class);
    }

    @Test
    void login_success_deletesTheAccountCounterAndTakesOneOffTheIpCounter() {
        refusal(attempt(EMAIL, "wrong"));
        refusal(attempt(EMAIL, "wrong"));

        success();

        assertThat(counters.counts).doesNotContainKey(AttemptKeys.loginByAccount("ann@example.com"));
        assertThat(counters.counts.get(AttemptKeys.loginByIp(IP)).count()).isEqualTo(2); // 3 hits, 1 given back
        for (var i = 0; i < 3; i++) { // failures after the success count from zero again
            assertThat(refusal(attempt(EMAIL, "wrong")).errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
        }
    }

    @Test
    void loginKeys_holdOnlyTheHashOfTheNormalisedEmail() {
        var key = AttemptKeys.loginByAccount(new EmailAddress("  Ann@Example.com ").value());

        assertThat(key)
                .startsWith("login:acct:")
                .hasSize("login:acct:".length() + 64)
                .doesNotContain("ann");
        assertThat(key).isEqualTo(AttemptKeys.loginByAccount("ann@example.com"));
    }

    @Test
    void login_accountWithConfirmedTotp_getsATicketAndNoSession() {
        totpAccounts.add(annId);

        var result = login.login(attempt(EMAIL, PASSWORD));

        var required = (Login.MfaRequired) result;
        assertThat(required.toString()).doesNotContain(required.ticket());
        assertThat(sessions.sessions).isEmpty();
        assertThat(sessions.refreshTokens).isEmpty();
        assertThat(ticketStore.tokens).singleElement().satisfies(token -> {
            assertThat(token.purpose()).isEqualTo(TokenPurpose.MFA_TICKET);
            assertThat(token.userId()).isEqualTo(annId);
            assertThat(token.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(5)));
            assertThat(token.tokenHash()).isNotEqualTo(required.ticket());
        });
    }

    @Test
    void login_activelyBannedAccountWithTheRightPassword_isTheSameAnswerAfterOneBcryptCheckAndCountsTheAttempt() {
        bannedAccounts.add(annId);
        var before = verifier.calls.get();

        var problem = refusal(attempt(EMAIL, PASSWORD));

        assertThat(verifier.calls.get() - before).isEqualTo(1);
        assertThat(problem.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
        assertThat(problem.getMessage()).isEqualTo("Email or password is wrong.");
        assertThat(sessions.sessions).isEmpty();
        assertThat(ticketStore.tokens).isEmpty();
        assertThat(counters.counts).containsKey(AttemptKeys.loginByAccount("ann@example.com"));
    }

    @Test
    void login_banThatWasLifted_letsTheAccountIn() {
        bannedAccounts.add(annId);
        refusal(attempt(EMAIL, PASSWORD));
        bannedAccounts.remove(annId);

        assertThat(success().session().accessToken()).isNotBlank();
    }

    @Test
    void login_accountDeletedBetweenTheCheckAndTheSession_isTheSameRefusal() {
        sessions.subjects.clear();

        assertThat(refusal(attempt(EMAIL, PASSWORD)).errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void login_scheduledDeletion_isCancelledAndTheSessionStarts() {
        deletionStore.add(
                annId,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().plus(Duration.ofDays(3)));

        var result = success().session();

        assertThat(result.accessToken()).isNotBlank();
        assertThat(deletionStore.rows.get(annId).status)
                .isEqualTo(com.edgefromzero.identity.account.domain.AccountStatus.ACTIVE);
        assertThat(deletionStore.rows.get(annId).dueAt).isNull();
    }

    @Test
    void login_scheduledDeletionButSecondFactorStillOwed_cancelsNothing() {
        totpAccounts.add(annId);
        deletionStore.add(
                annId,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().plus(Duration.ofDays(3)));

        assertThat(login.login(attempt(EMAIL, PASSWORD))).isInstanceOf(Login.MfaRequired.class);

        assertThat(deletionStore.rows.get(annId).status)
                .isEqualTo(com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED);
    }

    @Test
    void login_graceOverButTheJobNotRunYet_isTheSameRefusalAndStartsNoSession() {
        deletionStore.add(
                annId,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().minusSeconds(1));

        assertThat(refusal(attempt(EMAIL, PASSWORD)).errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);

        assertThat(sessions.sessions).isEmpty();
    }

    @Test
    void login_twentyParallelWrongLogins_atMostFiveReachThePasswordCheck() throws Exception {
        var pool = Executors.newFixedThreadPool(20);
        var start = new CountDownLatch(1);
        List<Callable<Class<?>>> tasks = new ArrayList<>();
        for (var i = 0; i < 20; i++) {
            tasks.add(() -> {
                start.await();
                var thrown = catchThrowable(() -> login.login(attempt(EMAIL, "wrong")));
                return thrown.getClass();
            });
        }
        var futures = tasks.stream().map(pool::submit).toList();
        start.countDown();
        var outcomes = new ArrayList<Class<?>>();
        for (var future : futures) {
            outcomes.add(future.get());
        }
        pool.shutdown();

        assertThat(verifier.calls.get()).isLessThanOrEqualTo(5);
        assertThat(outcomes.stream().filter(RateLimitedException.class::equals).count())
                .isGreaterThanOrEqualTo(15);
    }

    // ---- fakes ----------------------------------------------------------------------------------------------

    private static final class CountingVerifier implements PasswordVerifier {
        final AtomicInteger calls = new AtomicInteger();
        private final BCryptPasswordEncoder encoder;

        CountingVerifier(BCryptPasswordEncoder encoder) {
            this.encoder = encoder;
        }

        @Override
        public boolean matches(String rawPassword, String passwordHash) {
            calls.incrementAndGet();
            return encoder.matches(rawPassword, passwordHash);
        }
    }

    /** The window rules of the SQL statement, behind one lock like the single statement. */
    private static final class FakeCounters implements AttemptCounters, AttemptCounterReset {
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

    private static final class FakeAccounts implements LoginAccounts {
        private final Map<String, Credentialed> byEmail = new HashMap<>();

        void add(String email, UUID id, String hash) {
            if (hash != null) {
                byEmail.put(email, new Credentialed(id, hash));
            }
        }

        @Override
        public Optional<Credentialed> findByEmail(EmailAddress email, Instant now) {
            return Optional.ofNullable(byEmail.get(email.value()));
        }
    }

    private record SessionRow(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed) {}

    private record RefreshRow(String hash, UUID sessionId, Instant issuedAt, Instant expiresAt) {}

    private static final class FakeSessions implements SessionStore {
        final Map<UUID, Subject> subjects = new HashMap<>();
        final List<SessionRow> sessions = new ArrayList<>();
        final List<RefreshRow> refreshTokens = new ArrayList<>();
        final Map<UUID, Instant> lastLogin = new HashMap<>();

        @Override
        public Optional<Subject> findSubject(UUID userId) {
            return Optional.ofNullable(subjects.get(userId));
        }

        @Override
        public void insertSession(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed, Instant now) {
            sessions.add(new SessionRow(id, userId, userAgent, ip, mfaPassed));
        }

        @Override
        public void insertRefreshToken(String tokenHash, UUID sessionId, Instant issuedAt, Instant expiresAt) {
            refreshTokens.add(new RefreshRow(tokenHash, sessionId, issuedAt, expiresAt));
        }

        @Override
        public void markLogin(UUID userId, Instant now) {
            lastLogin.put(userId, now);
        }
    }
}
