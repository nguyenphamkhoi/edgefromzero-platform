package com.edgefromzero.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RequestRateLimiterTest {

    /** A clock the test moves by hand. */
    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));

        void advance(Duration duration) {
            now.updateAndGet(i -> i.plus(duration));
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    private final MutableClock clock = new MutableClock();

    private RequestRateLimiter limiter(double perSecond, int burst) {
        return new RequestRateLimiter(clock, perSecond, burst, Duration.ofMinutes(10));
    }

    @Test
    void tryAcquire_overBurst_isRefusedWithRetryAfter() {
        var limiter = limiter(20, 3);

        for (var i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("ip:a").allowed()).isTrue();
        }
        var refused = limiter.tryAcquire("ip:a");

        assertThat(refused.allowed()).isFalse();
        assertThat(refused.retryAfterSeconds()).isEqualTo(1);
    }

    @Test
    void tryAcquire_afterTimePasses_refillsAtTheConfiguredRate() {
        var limiter = limiter(2, 2);
        limiter.tryAcquire("k");
        limiter.tryAcquire("k");
        assertThat(limiter.tryAcquire("k").allowed()).isFalse();

        clock.advance(Duration.ofMillis(500));

        assertThat(limiter.tryAcquire("k").allowed()).isTrue();
        assertThat(limiter.tryAcquire("k").allowed()).isFalse();
    }

    @Test
    void tryAcquire_slowRate_retryAfterRoundsUpToSeconds() {
        var limiter = limiter(0.1, 1);
        limiter.tryAcquire("k");

        assertThat(limiter.tryAcquire("k").retryAfterSeconds()).isEqualTo(10);
    }

    @Test
    void tryAcquire_differentKeys_haveSeparateBuckets() {
        var limiter = limiter(1, 1);

        assertThat(limiter.tryAcquire("ip:a").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:b").allowed()).isTrue();
        assertThat(limiter.tryAcquire("ip:a").allowed()).isFalse();
    }

    @Test
    void tryAcquire_idleBucketsAreDropped() {
        var limiter = limiter(1, 1);
        limiter.tryAcquire("old");
        clock.advance(Duration.ofMinutes(11));

        limiter.tryAcquire("new");

        assertThat(limiter.size()).isEqualTo(1);
    }

    @Test
    void tryAcquire_100ParallelRequestsFromOneKey_exactlyBurstPass() throws Exception {
        var limiter = limiter(20, 40);
        var threads = 100;
        var allowed = new AtomicInteger();
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<?>>();
            for (var i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    if (limiter.tryAcquire("ip:same").allowed()) {
                        allowed.incrementAndGet();
                    }
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (var future : futures) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(allowed.get()).isEqualTo(40);
    }

    @Test
    void constructor_nonPositiveRate_isRejected() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> limiter(0, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
