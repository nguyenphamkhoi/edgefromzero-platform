package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuditEntryTest {

    @Test
    void new_systemActionWithoutActorAndIp_isValid() {
        var entry = new AuditEntry(null, "system", "post.published", "post", "p1", null, null, null, Instant.EPOCH);

        assertThat(entry.actorId()).isNull();
        assertThat(entry.actorLabel()).isEqualTo("system");
    }

    @Test
    void new_blankAction_isRejected() {
        assertThatThrownBy(() -> new AuditEntry(null, "system", " ", "post", "p1", null, null, null, Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void new_missingOccurredAt_isRejected() {
        assertThatThrownBy(() -> new AuditEntry(null, "system", "post.published", "post", "p1", null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
