package com.edgefromzero.common.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdsTest {

    @Test
    void newId_always_hasVersion7AndRfcVariant() {
        var id = Ids.newId();

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void newId_withFixedClock_carriesTheMillisecondsInTheFirst48Bits() {
        long millis = 1_800_000_000_000L;

        var id = Ids.newId(() -> millis);

        assertThat(id.getMostSignificantBits() >>> 16).isGreaterThanOrEqualTo(millis);
    }

    @Test
    void newId_manyInOneMillisecond_areStrictlyIncreasingAndUnique() {
        var ids = new ArrayList<UUID>();
        for (int i = 0; i < 20_000; i++) {
            ids.add(Ids.newId(() -> 1_800_000_000_001L));
        }

        for (int i = 1; i < ids.size(); i++) {
            assertThat(compare(ids.get(i - 1), ids.get(i))).isNegative();
        }
        assertThat(new HashSet<>(ids)).hasSameSizeAs(ids);
    }

    @Test
    void newId_whenTheClockMovesBackwards_staysIncreasing() {
        var first = Ids.newId(() -> 1_800_000_000_100L);

        var second = Ids.newId(() -> 1_800_000_000_000L);

        assertThat(compare(first, second)).isNegative();
    }

    @Test
    void newId_acrossMilliseconds_isIncreasing() {
        var first = Ids.newId(() -> 1_800_000_000_200L);

        var second = Ids.newId(() -> 1_800_000_000_201L);

        assertThat(compare(first, second)).isNegative();
    }

    private static int compare(UUID a, UUID b) {
        int high = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return high != 0 ? high : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    }
}
