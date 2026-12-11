package com.edgefromzero.identity.totp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.PasswordHasher;
import com.edgefromzero.identity.totp.domain.Base32;
import com.edgefromzero.identity.totp.domain.RecoveryCodes;
import com.edgefromzero.identity.totp.domain.Totp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * IDN-09: a member's own two-factor settings. Not transactional itself: attempts are counted before the check and must
 * survive a refusal (ADR 0006); the multi-row writes go through {@link TotpChanges}.
 */
@Service
public class TwoFactor {

    static final String ISSUER = "EdgeFromZero";

    /** The new secret, shown once; never returned again. */
    public record Setup(String secret, String otpauthUrl) {

        @Override
        public String toString() {
            return "Setup[***]";
        }
    }

    /** What the settings page shows. */
    public record Status(boolean enabled, Instant confirmedAt, int recoveryCodesLeft) {}

    private final TotpStore store;
    private final SecretCipher cipher;
    private final TotpAttempts attempts;
    private final CodeChecker checker;
    private final TotpChanges changes;
    private final PasswordHasher hasher;
    private final TotpReauth reauth;
    private final Clock clock;

    public TwoFactor(
            TotpStore store,
            SecretCipher cipher,
            TotpAttempts attempts,
            CodeChecker checker,
            TotpChanges changes,
            PasswordHasher hasher,
            TotpReauth reauth,
            Clock clock) {
        this.store = store;
        this.cipher = cipher;
        this.attempts = attempts;
        this.checker = checker;
        this.changes = changes;
        this.hasher = hasher;
        this.reauth = reauth;
        this.clock = clock;
    }

    /**
     * Starts (or restarts) setup: a new unconfirmed secret. The member proves who they are first ({@link TotpReauth}),
     * so a stolen access token cannot enrol its own authenticator; {@code sessionId} is the token's {@code sid}.
     */
    public Setup setup(UUID userId, UUID sessionId, String password) {
        var member = member(userId);
        reauth.require(userId, sessionId, password);
        var secret = Totp.newSecret();
        if (!store.replacePending(userId, cipher.encrypt(secret), clock.instant())) {
            throw new BusinessException(
                    IdentityErrorCode.TOTP_ALREADY_ENABLED, "Two-factor authentication is already on.");
        }
        var base32 = Base32.encode(secret);
        return new Setup(base32, Totp.otpauthUrl(ISSUER, member.handle(), base32));
    }

    /** Confirms setup with one valid code and returns the ten recovery codes, shown once. */
    public List<String> confirm(UUID userId, UUID sessionId, String code, String ip) {
        var member = member(userId);
        var factor = store.findFactor(userId)
                .filter(f -> !f.confirmed())
                .orElseThrow(() -> new BusinessException(
                        IdentityErrorCode.TOTP_NOT_PENDING, "Two-factor setup is not waiting for a code."));
        var now = clock.instant();
        attempts.count(userId, null, now);
        var step = Totp.matchingStep(cipher.decrypt(factor.secretEncrypted()), code == null ? null : code.trim(), now);
        if (step.isEmpty()) {
            throw invalidCode();
        }
        var codes = RecoveryCodes.generate();
        changes.enable(
                member,
                sessionId,
                step.getAsLong(),
                codes.stream().map(hasher::hash).toList(),
                ip);
        attempts.succeeded(userId, null);
        return codes;
    }

    /** Turns two-factor authentication off for a member without a staff role; needs a code or a recovery code. */
    public void disable(UUID userId, String code, String ip) {
        var member = member(userId);
        if (store.findFactor(userId).filter(TotpStore.Factor::confirmed).isEmpty()) {
            throw new BusinessException(IdentityErrorCode.TOTP_NOT_ENABLED, "Two-factor authentication is not on.");
        }
        if (member.staff()) {
            throw new BusinessException(
                    IdentityErrorCode.TOTP_REQUIRED_FOR_STAFF,
                    "Two-factor authentication is required for staff accounts.");
        }
        var now = clock.instant();
        attempts.count(userId, null, now);
        if (checker.check(userId, code, now).isEmpty()) {
            throw invalidCode();
        }
        changes.disable(member, ip);
        attempts.succeeded(userId, null);
    }

    public Status status(UUID userId) {
        member(userId);
        var factor = store.findFactor(userId).filter(TotpStore.Factor::confirmed);
        return new Status(
                factor.isPresent(),
                factor.map(TotpStore.Factor::confirmedAt).orElse(null),
                factor.isPresent() ? store.unusedRecoveryCount(userId) : 0);
    }

    private TotpStore.Member member(UUID userId) {
        return store.findMember(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found."));
    }

    private static BusinessException invalidCode() {
        return new BusinessException(IdentityErrorCode.MFA_CODE_INVALID, "That code is not valid.");
    }
}
