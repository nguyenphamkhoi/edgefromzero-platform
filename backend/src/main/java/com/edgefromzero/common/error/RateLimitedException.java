package com.edgefromzero.common.error;

/** An attempt limit was exceeded: answered {@code 429 RATE_LIMITED} with a {@code Retry-After} header. */
public class RateLimitedException extends BusinessException {

    private final long retryAfterSeconds;

    public RateLimitedException(long retryAfterSeconds) {
        super(CommonErrorCode.RATE_LIMITED, "Too many requests. Try again later.");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
