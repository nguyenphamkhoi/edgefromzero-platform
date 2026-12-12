package com.edgefromzero.forum.tag.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TagSelectionTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    @Test
    void of_upToThreeDistinctIds_keepsThemInOrder() {
        assertThat(TagSelection.of(List.of(c, a, b))).containsExactly(c, a, b);
        assertThat(TagSelection.of(List.of())).isEmpty();
        assertThat(TagSelection.of(null)).isEmpty();
    }

    @Test
    void of_fourIds_isRejected() {
        assertThatThrownBy(() -> TagSelection.of(List.of(a, b, c, UUID.randomUUID())))
                .isInstanceOf(TagRejectedException.class)
                .hasMessageContaining("at most 3");
    }

    @Test
    void of_repeatedOrEmptyId_isRejected() {
        assertThatThrownBy(() -> TagSelection.of(List.of(a, a))).isInstanceOf(TagRejectedException.class);
        assertThatThrownBy(() -> TagSelection.of(Arrays.asList(a, null))).isInstanceOf(TagRejectedException.class);
    }
}
