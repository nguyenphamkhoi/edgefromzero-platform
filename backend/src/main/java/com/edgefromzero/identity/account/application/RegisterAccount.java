package com.edgefromzero.identity.account.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.DisplayName;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.Handle;
import com.edgefromzero.identity.account.domain.PasswordPolicy;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * IDN-01: a guest registers. Not transactional itself: the attempt is counted and committed before any check (ADR
 * 0006), the password is hashed once (BCrypt) whether or not the address is known, and the database work runs in
 * {@link AccountRegistrar}. A known address gets the same answer as a new one. While the site setting
 * {@code registration.open} is off (ADM-05) every registration is {@code 403 REGISTRATION_CLOSED}, before the counter.
 */
@Service
public class RegisterAccount {

    static final int MAX_ATTEMPTS_PER_WINDOW = 5;
    static final Duration WINDOW = Duration.ofHours(1);

    private final AttemptCounters counters;
    private final CaptchaVerifier captcha;
    private final PasswordPolicy passwordPolicy;
    private final PasswordHasher hasher;
    private final AccountRegistrar registrar;
    private final SiteSettings siteSettings;
    private final Clock clock;

    public RegisterAccount(
            AttemptCounters counters,
            CaptchaVerifier captcha,
            PasswordPolicy passwordPolicy,
            PasswordHasher hasher,
            AccountRegistrar registrar,
            SiteSettings siteSettings,
            Clock clock) {
        this.counters = counters;
        this.captcha = captcha;
        this.passwordPolicy = passwordPolicy;
        this.hasher = hasher;
        this.registrar = registrar;
        this.siteSettings = siteSettings;
        this.clock = clock;
    }

    public void register(RegisterCommand command, String clientIp) {
        if (!siteSettings.get(SiteSettingKeys.REGISTRATION_OPEN)) {
            throw new BusinessException(IdentityErrorCode.REGISTRATION_CLOSED, "Registration is closed.");
        }
        var now = clock.instant();
        var attempts = counters.hit(AttemptKeys.registerByIp(clientIp), WINDOW, now);
        if (attempts.exceeds(MAX_ATTEMPTS_PER_WINDOW)) {
            throw new RateLimitedException(attempts.retryAfterSeconds(WINDOW, now));
        }
        if (command.website() != null && !command.website().isBlank()) {
            return; // honeypot (ADR 0012): the same answer, nothing stored, nothing sent
        }
        if (!captcha.verify(command.captchaToken(), clientIp)) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "The captcha check failed. Try again.");
        }
        var account = validated(command, now);
        var passwordHash = hasher.hash(command.password());
        try {
            registrar.create(account, passwordHash);
        } catch (AccountConflictException conflict) {
            if (conflict.field() != AccountConflictException.Field.EMAIL) {
                throw new BusinessException(IdentityErrorCode.HANDLE_TAKEN, "This handle is taken.");
            }
            registrar.repeated(account.email());
        }
    }

    private Account validated(RegisterCommand command, Instant now) {
        try {
            var email = new EmailAddress(command.email());
            var displayName = new DisplayName(command.displayName());
            var handle = new Handle(command.handle());
            passwordPolicy.check(command.password());
            return Account.register(Ids.newId(), email, handle, displayName, now);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(IdentityErrorCode.of(rejected.problem()), rejected.getMessage());
        }
    }
}
