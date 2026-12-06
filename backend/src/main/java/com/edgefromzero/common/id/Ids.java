package com.edgefromzero.common.id;

import java.security.SecureRandom;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * UUID version 7 (RFC 9562): 48 bits of Unix milliseconds, a 12-bit counter, 62 random bits. Ids made by one JVM are
 * strictly increasing, also within one millisecond (the counter grows; when it is full the timestamp moves ahead).
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int COUNTER_MAX = 0xFFF;
    private static final Object LOCK = new Object();

    private static long lastMillis = -1;
    private static int counter;

    private Ids() {}

    public static UUID newId() {
        return newId(System::currentTimeMillis);
    }

    static UUID newId(LongSupplier millisSource) {
        long millis;
        int count;
        synchronized (LOCK) {
            millis = millisSource.getAsLong();
            if (millis > lastMillis) {
                lastMillis = millis;
                counter = RANDOM.nextInt(COUNTER_MAX / 2); // leave room to count up within the millisecond
            } else if (counter < COUNTER_MAX) {
                counter++;
            } else {
                lastMillis++;
                counter = 0;
            }
            millis = lastMillis;
            count = counter;
        }
        long random = RANDOM.nextLong();
        long high = (millis << 16) | (0x7L << 12) | count;
        long low = (random & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(high, low);
    }
}
