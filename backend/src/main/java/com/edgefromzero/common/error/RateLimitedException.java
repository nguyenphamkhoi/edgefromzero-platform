package com.edgefromzero.common.error;

/** An attempt limit was exceeded: answered {@code 429 RATE_LIMITED} with a {@code Retry-After} header. */
public class RateLimitedException extends BusinessException {

    private final long retryAfterSeconds;

    public RateLimitedException(long retryAfterSeconds) {
        super(CommonErrorCode.RATE_LIMITED, "Too many requests. Try again later.");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    /** A {@code 429} with a code of its own, such as {@code CHART_READER_BUSY}, and the same {@code Retry-After}. */
    public RateLimitedException(ErrorCode errorCode, String message, long retryAfterSeconds) {
        super(errorCode, message);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
