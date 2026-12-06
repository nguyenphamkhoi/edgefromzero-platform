package com.edgefromzero.common.web;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory token buckets, one per key. A bucket holds up to {@code burst} tokens and refills {@code perSecond} tokens
 * a second; a request takes one. Buckets idle for {@code idleExpiry} are dropped (swept at most once a minute while
 * requests arrive).
 */
public class RequestRateLimiter {

    /** The answer for one request: allowed, or refused with the seconds to wait. */
    public record Decision(boolean allowed, long retryAfterSeconds) {}

    private static final Decision ALLOWED = new Decision(true, 0);
    private static final long SWEEP_EVERY_MILLIS = 60_000;

    private static final class Bucket {
        private double tokens;
        private long lastMillis;

        Bucket(double tokens, long nowMillis) {
            this.tokens = tokens;
            this.lastMillis = nowMillis;
        }
    }

    private final Clock clock;
    private final double perSecond;
    private final double burst;
    private final long idleMillis;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastSweep;

    public RequestRateLimiter(Clock clock, double perSecond, int burst, Duration idleExpiry) {
        if (perSecond <= 0 || burst < 1) {
            throw new IllegalArgumentException("perSecond must be positive and burst at least 1");
        }
        this.clock = clock;
        this.perSecond = perSecond;
        this.burst = burst;
        this.idleMillis = idleExpiry.toMillis();
        this.lastSweep = new AtomicLong(clock.millis());
    }

    public Decision tryAcquire(String key) {
        var now = clock.millis();
        sweep(now);
        var bucket = buckets.computeIfAbsent(key, k -> new Bucket(burst, now));
        synchronized (bucket) {
            var elapsed = Math.max(0, now - bucket.lastMillis);
            bucket.tokens = Math.min(burst, bucket.tokens + elapsed * perSecond / 1000.0);
            bucket.lastMillis = now;
            if (bucket.tokens >= 1) {
                bucket.tokens -= 1;
                return ALLOWED;
            }
            var seconds = (long) Math.ceil((1 - bucket.tokens) / perSecond);
            return new Decision(false, Math.max(1, seconds));
        }
    }

    int size() {
        return buckets.size();
    }

    private void sweep(long now) {
        var last = lastSweep.get();
        if (now - last < SWEEP_EVERY_MILLIS || !lastSweep.compareAndSet(last, now)) {
            return;
        }
        buckets.entrySet().removeIf(entry -> {
            var bucket = entry.getValue();
            synchronized (bucket) {
                return now - bucket.lastMillis >= idleMillis;
            }
        });
    }
}
