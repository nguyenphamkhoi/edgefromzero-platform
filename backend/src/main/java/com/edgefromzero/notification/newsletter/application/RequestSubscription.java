package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.web.RequestRateLimiter;
import com.edgefromzero.notification.newsletter.domain.NewsletterAddress;
import java.time.Clock;
import java.time.Duration;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * NTF-06: a Guest asks for the Newsletter through the form. Not transactional itself: the request is counted first (3
 * an hour per client IP, in memory, ADR 0012), also when the honeypot is filled; a filled honeypot then ends with the
 * same answer and nothing stored; the captcha runs next; the database work is {@link PendingSubscriptions}. The answer
 * is the same for a new, pending, confirmed or unsubscribed address. The address and the IP are never logged.
 */
@Service
public class RequestSubscription {

    static final int REQUESTS_PER_HOUR = 3;

    /** The form's fields; {@code website} is the honeypot. */
    public record Command(
            String email,
            @Nullable String website,
            @Nullable String captchaToken) {

        @Override
        public String toString() {
            return "Command[***]";
        }
    }

    private final RequestRateLimiter limiter;
    private final CaptchaVerifier captcha;
    private final PendingSubscriptions pending;
    private final Clock clock;

    public RequestSubscription(CaptchaVerifier captcha, PendingSubscriptions pending, Clock clock) {
        this.limiter =
                new RequestRateLimiter(clock, REQUESTS_PER_HOUR / 3600.0, REQUESTS_PER_HOUR, Duration.ofHours(1));
        this.captcha = captcha;
        this.pending = pending;
        this.clock = clock;
    }

    public void requestNewsletterSubscription(Command command, String clientIp) {
        var decision = limiter.tryAcquire(clientIp);
        if (!decision.allowed()) {
            throw new RateLimitedException(decision.retryAfterSeconds());
        }
        if (command.website() != null && !command.website().isBlank()) {
            return; // honeypot (ADR 0012): the same answer, nothing stored, nothing sent
        }
        if (!captcha.verify(command.captchaToken(), clientIp)) {
            throw new BusinessException(CommonErrorCode.CAPTCHA_FAILED, "The captcha check failed. Try again.");
        }
        var address = NewsletterAddress.parse(command.email())
                .orElseThrow(
                        () -> new BusinessException(CommonErrorCode.VALIDATION_FAILED, "Enter a valid email address."));
        pending.request(address, clock.instant());
    }
}
