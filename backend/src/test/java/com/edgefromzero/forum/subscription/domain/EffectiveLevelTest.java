package com.edgefromzero.forum.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class EffectiveLevelTest {

    @Test
    void ofThread_threadRow_winsOverTheCategoryRow() {
        assertThat(EffectiveLevel.ofThread(Optional.of(WatchLevel.NORMAL), Optional.of(WatchLevel.WATCHING)))
                .isEqualTo(new EffectiveLevel(WatchLevel.NORMAL, false));
        assertThat(EffectiveLevel.ofThread(Optional.of(WatchLevel.MUTED), Optional.empty()))
                .isEqualTo(new EffectiveLevel(WatchLevel.MUTED, false));
    }

    @Test
    void ofThread_noThreadRow_inheritsTheCategoryRowOrNormal() {
        assertThat(EffectiveLevel.ofThread(Optional.empty(), Optional.of(WatchLevel.WATCHING)))
                .isEqualTo(new EffectiveLevel(WatchLevel.WATCHING, true));
        assertThat(EffectiveLevel.ofThread(Optional.empty(), Optional.empty()))
                .isEqualTo(new EffectiveLevel(WatchLevel.NORMAL, true));
    }

    @Test
    void ofCategory_rowOrTheDefault() {
        assertThat(EffectiveLevel.ofCategory(Optional.of(WatchLevel.MUTED)))
                .isEqualTo(new EffectiveLevel(WatchLevel.MUTED, false));
        assertThat(EffectiveLevel.ofCategory(Optional.empty())).isEqualTo(new EffectiveLevel(WatchLevel.NORMAL, true));
    }

    @Test
    void new_missingLevel_isRefused() {
        assertThatThrownBy(() -> new EffectiveLevel(null, true)).isInstanceOf(NullPointerException.class);
    }
}
