package com.edgefromzero.identity.totp.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.deletion.FakeDeletionStore;
import com.edgefromzero.identity.deletion.application.CancelDeletionOnLogin;
import com.edgefromzero.identity.login.application.MfaTickets;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.session.application.SessionStarter;
import com.edgefromzero.identity.session.application.SessionStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.totp.FakeTotpStore;
import com.edgefromzero.identity.totp.application.TwoFactorTest.FakeCounters;
import com.edgefromzero.identity.totp.domain.Base32;
import com.edgefromzero.identity.totp.domain.Totp;
import com.edgefromzero.identity.totp.infrastructure.AesGcmSecretCipher;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** The second login step without Spring or a database: ticket, code, recovery code, limits, session with mfa. */
class LoginTotpTest {

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:10Z"));
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4);
    private final FakeTotpStore store = new FakeTotpStore();
    private final FakeOneTimeTokens ticketStore = new FakeOneTimeTokens();
    private final FakeCounters counters = new FakeCounters();
    private final List<Boolean> sessionMfa = new ArrayList<>();
    private final UUID ann = UUID.randomUUID();
    private byte[] secret;
    private List<String> recoveryCodes;
    private final Set<UUID> banned = new java.util.HashSet<>();
    private final FakeDeletionStore deletionStore = new FakeDeletionStore();
    private MfaTickets tickets;
    private LoginTotp loginTotp;
    private final RecoveryCodeAudit recoveryAudit = org.mockito.Mockito.mock(RecoveryCodeAudit.class);

    @BeforeEach
    void setUp() {
        PemKeyFiles.generate(dir, "k1");
        var keys = new SigningKeys(
                new InMemoryStore(), new SigningKeySettings(dir, "k1", false, Duration.ofMinutes(15)), clock);
        keys.activateConfiguredKey();
        JWKSource<SecurityContext> source = (selector, context) -> selector.select(new JWKSet(keys.activeKey()));
        var issuer = new AccessTokenIssuer(
                new NimbusJwtEncoder(source), keys, clock, "https://beta.example.test", Duration.ofMinutes(15));
        var starter = new SessionStarter(new RecordingSessions(), issuer, clock);
        var cipher = new AesGcmSecretCipher(new byte[32]);
        var attempts = new TotpAttempts(counters, counters);
        var checker = new CodeChecker(store, cipher, bcrypt::matches);
        tickets = new MfaTickets(ticketStore);
        loginTotp = new LoginTotp(
                ticketStore,
                attempts,
                checker,
                starter,
                clock,
                (id, now) -> banned.contains(id),
                new CancelDeletionOnLogin(deletionStore, org.mockito.Mockito.mock(AuditRecorder.class)),
                recoveryAudit);

        store.addMember(ann, "ann", false);
        var session = UUID.randomUUID();
        store.sessionCreatedAt.put(session, clock.instant());
        var twoFactor = new TwoFactor(
                store,
                cipher,
                attempts,
                checker,
                new TotpChanges(
                        store,
                        org.mockito.Mockito.mock(com.edgefromzero.identity.session.application.RefreshTokenStore.class),
                        org.mockito.Mockito.mock(com.edgefromzero.common.event.AuditRecorder.class),
                        clock),
                bcrypt::encode,
                TwoFactorTest.reauth(
                        store, clock, counters, java.util.Map.of(ann, "hash-of-" + TwoFactorTest.PASSWORD)),
                clock);
        secret = Base32.decode(
                twoFactor.setup(ann, session, TwoFactorTest.PASSWORD).secret());
        recoveryCodes = twoFactor.confirm(ann, null, code(), "ip");
        clock.advance(Duration.ofSeconds(60));
    }

    private String code() {
        return Totp.code(secret, Totp.stepAt(clock.instant()));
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
    void login_validCode_startsASessionWithTheSecondFactorPassed() throws Exception {
        var ticket = tickets.issue(ann, clock.instant());

        var started = loginTotp.login(ticket, code(), "UA", "203.0.113.7");

        var claims = SignedJWT.parse(started.accessToken()).getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(ann.toString());
        assertThat(claims.getBooleanClaim("mfa")).isTrue();
        assertThat(sessionMfa).containsExactly(true);
    }

    @Test
    void login_validCodeOnAScheduledDeletion_cancelsIt() {
        deletionStore.add(
                ann,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().plus(Duration.ofDays(3)));
        var ticket = tickets.issue(ann, clock.instant());

        loginTotp.login(ticket, code(), "UA", "ip");

        assertThat(deletionStore.rows.get(ann).status)
                .isEqualTo(com.edgefromzero.identity.account.domain.AccountStatus.ACTIVE);
    }

    @Test
    void login_wrongCodeOnAScheduledDeletion_cancelsNothing() {
        deletionStore.add(
                ann,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().plus(Duration.ofDays(3)));
        var ticket = tickets.issue(ann, clock.instant());

        refusal(() -> loginTotp.login(ticket, "000000", "UA", "ip"));

        assertThat(deletionStore.rows.get(ann).status)
                .isEqualTo(com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED);
    }

    @Test
    void login_validCodeAfterTheGraceEnded_isRefusedAsInvalidCredentials() {
        deletionStore.add(
                ann,
                "ann",
                com.edgefromzero.identity.account.domain.AccountStatus.DELETION_SCHEDULED,
                clock.instant().minusSeconds(1));
        var ticket = tickets.issue(ann, clock.instant());

        var refused = refusal(() -> loginTotp.login(ticket, code(), "UA", "ip"));

        assertThat(refused.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
        assertThat(sessionMfa).isEmpty();
    }

    @Test
    void login_bannedAccountWithAValidCode_isRefusedAsInvalidCredentialsAndStartsNoSession() {
        var ticket = tickets.issue(ann, clock.instant());
        banned.add(ann);

        var refused = refusal(() -> loginTotp.login(ticket, code(), "UA", "ip"));

        assertThat(refused.errorCode()).isEqualTo(IdentityErrorCode.INVALID_CREDENTIALS);
        assertThat(sessionMfa).isEmpty();
    }

    @Test
    void login_bannedAccountWithAWrongCode_givesTheSameAnswerAsAnyoneElse() {
        var ticket = tickets.issue(ann, clock.instant());
        banned.add(ann);

        var refused = refusal(() -> loginTotp.login(ticket, "000000", "UA", "ip"));

        assertThat(refused.errorCode()).isEqualTo(IdentityErrorCode.LOGIN_MFA_CODE_INVALID);
    }

    @Test
    void login_ticketIsSingleUse() {
        var ticket = tickets.issue(ann, clock.instant());
        loginTotp.login(ticket, code(), "UA", "ip");
        clock.advance(Duration.ofSeconds(30));

        assertThat(refusal(() -> loginTotp.login(ticket, code(), "UA", "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.MFA_TICKET_INVALID);
    }

    @Test
    void login_recoveryCode_worksOnceOnly() {
        var first = tickets.issue(ann, clock.instant());
        var second = tickets.issue(ann, clock.instant());

        loginTotp.login(first, recoveryCodes.get(0), "UA", "ip");

        assertThat(refusal(() -> loginTotp.login(second, recoveryCodes.get(0), "UA", "ip"))
                        .errorCode())
                .isEqualTo(IdentityErrorCode.LOGIN_MFA_CODE_INVALID);
        assertThat(loginTotp.login(second, recoveryCodes.get(1), "UA", "ip")).isNotNull();
    }

    @Test
    void login_recoveryCode_isAudited() {
        var ticket = tickets.issue(ann, clock.instant());

        loginTotp.login(ticket, recoveryCodes.get(0), "UA", "203.0.113.7");

        org.mockito.Mockito.verify(recoveryAudit).recordUsed(ann, "203.0.113.7", clock.instant());
    }

    @Test
    void login_totpCode_isNotAuditedAsARecoveryCode() {
        var ticket = tickets.issue(ann, clock.instant());

        loginTotp.login(ticket, code(), "UA", "203.0.113.7");

        org.mockito.Mockito.verifyNoInteractions(recoveryAudit);
    }

    @Test
    void login_wrongCode_is401InvalidCodeAndTheTicketSurvives() {
        var ticket = tickets.issue(ann, clock.instant());

        var refused = refusal(() -> loginTotp.login(ticket, "000000", "UA", "ip"));

        assertThat(refused.errorCode()).isEqualTo(IdentityErrorCode.LOGIN_MFA_CODE_INVALID);
        assertThat(refused.errorCode().code()).isEqualTo("MFA_CODE_INVALID");
        assertThat(loginTotp.login(ticket, code(), "UA", "ip")).isNotNull();
    }

    @Test
    void login_unknownOrExpiredTicket_isInvalid() {
        assertThat(refusal(() -> loginTotp.login("nonsense", code(), "UA", "ip"))
                        .errorCode())
                .isEqualTo(IdentityErrorCode.MFA_TICKET_INVALID);
        var ticket = tickets.issue(ann, clock.instant());
        clock.advance(MfaTickets.LIFETIME.plusSeconds(1));

        assertThat(refusal(() -> loginTotp.login(ticket, code(), "UA", "ip")).errorCode())
                .isEqualTo(IdentityErrorCode.MFA_TICKET_INVALID);
    }

    @Test
    void login_sixthAttemptOnATicket_isRateLimitedEvenWithTheRightCode() {
        var ticket = tickets.issue(ann, clock.instant());
        for (var i = 0; i < 5; i++) {
            refusal(() -> loginTotp.login(ticket, "000000", "UA", "ip"));
        }

        assertThatThrownBy(() -> loginTotp.login(ticket, code(), "UA", "ip")).isInstanceOf(RateLimitedException.class);
    }

    @Test
    void login_eleventhAttemptOnAnAccountAcrossTickets_isRateLimited() {
        for (var i = 0; i < 10; i++) {
            var ticket = tickets.issue(ann, clock.instant());
            refusal(() -> loginTotp.login(ticket, "000000", "UA", "ip"));
        }
        var fresh = tickets.issue(ann, clock.instant());

        assertThatThrownBy(() -> loginTotp.login(fresh, code(), "UA", "ip")).isInstanceOf(RateLimitedException.class);
    }

    private final class RecordingSessions implements SessionStore {
        private final Map<UUID, Subject> subjects = new HashMap<>();

        @Override
        public Optional<Subject> findSubject(UUID userId) {
            return Optional.of(new Subject("ann", "Ann", Set.of(Role.MEMBER), true));
        }

        @Override
        public void insertSession(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed, Instant now) {
            sessionMfa.add(mfaPassed);
        }

        @Override
        public void insertRefreshToken(String tokenHash, UUID sessionId, Instant issuedAt, Instant expiresAt) {}

        @Override
        public void markLogin(UUID userId, Instant now) {}
    }
}
