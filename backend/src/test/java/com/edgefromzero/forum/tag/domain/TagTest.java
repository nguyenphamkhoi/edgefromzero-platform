package com.edgefromzero.forum.tag.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TagTest {

    private static final Instant NOW = Instant.parse("2026-12-12T05:00:00Z");

    @Test
    void rename_newName_changesTheNameAndKeepsTheSlug() {
        var tag = Tag.create(UUID.randomUUID(), TagName.of("Risk"), NOW);

        var changed = tag.rename(TagName.of("Risk management"), NOW.plusSeconds(60));

        assertThat(changed).isTrue();
        assertThat(tag.name()).isEqualTo("Risk management");
        assertThat(tag.slug()).isEqualTo("risk");
        assertThat(tag.updatedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void rename_sameName_changesNothing() {
        var tag = Tag.create(UUID.randomUUID(), TagName.of("Risk"), NOW);

        assertThat(tag.rename(TagName.of(" Risk "), NOW.plusSeconds(60))).isFalse();
        assertThat(tag.updatedAt()).isEqualTo(NOW);
    }
}
