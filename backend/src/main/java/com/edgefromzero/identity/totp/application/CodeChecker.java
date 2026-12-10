package com.edgefromzero.identity.totp.application;

import com.edgefromzero.identity.account.application.PasswordVerifier;
import com.edgefromzero.identity.totp.domain.RecoveryCodes;
import com.edgefromzero.identity.totp.domain.Totp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Checks what a member typed against a confirmed factor: a 6-digit code (each step accepted once, one conditional UPDATE)
 * or an unused recovery code (BCrypt, marked used by one conditional UPDATE). Not transactional: each store call is atomic,
 * so two parallel requests with the same code give one winner.
 */
@Service
public class CodeChecker {

    /** Which kind of code was accepted. */
    public enum Accepted {
        TOTP,
        RECOVERY
    }

    private final TotpStore store;
    private final SecretCipher cipher;
    private final PasswordVerifier verifier;

    public CodeChecker(TotpStore store, SecretCipher cipher, PasswordVerifier verifier) {
        this.store = store;
        this.cipher = cipher;
        this.verifier = verifier;
    }

    public Optional<Accepted> check(UUID userId, String submitted, Instant now) {
        var factor = store.findFactor(userId).filter(TotpStore.Factor::confirmed);
        if (factor.isEmpty() || submitted == null) {
            return Optional.empty();
        }
        var code = submitted.trim();
        if (code.matches("\\d{" + Totp.DIGITS + "}")) {
            var step = Totp.matchingStep(cipher.decrypt(factor.get().secretEncrypted()), code, now);
            return step.isPresent() && store.useStep(userId, step.getAsLong())
                    ? Optional.of(Accepted.TOTP)
                    : Optional.empty();
        }
        var recovery = RecoveryCodes.normalise(code);
        if (recovery == null) {
            return Optional.empty();
        }
        for (var hash : store.unusedRecoveryHashes(userId)) {
            if (verifier.matches(recovery, hash)) {
                return store.markRecoveryUsed(userId, hash, now) ? Optional.of(Accepted.RECOVERY) : Optional.empty();
            }
        }
        return Optional.empty();
    }
}
