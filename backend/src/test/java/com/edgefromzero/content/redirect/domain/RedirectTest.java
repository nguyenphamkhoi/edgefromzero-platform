package com.edgefromzero.content.redirect.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RedirectTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final Map<RedirectPath, RedirectPath> table = new HashMap<>();

    private static RedirectPath p(String slug) {
        return RedirectPath.ofSlug(slug);
    }

    private RedirectPath follow(RedirectPath from, RedirectPath to) {
        return Redirect.finalTarget(from, to, path -> Optional.ofNullable(table.get(path)));
    }

    @Test
    void create_fromEqualsTo_isALoop() {
        assertThatThrownBy(() -> Redirect.create(UUID.randomUUID(), p("a"), p("a"), NOW))
                .isInstanceOf(RedirectLoopException.class);
    }

    @Test
    void create_twoPaths_isA301WithoutHits() {
        var redirect = Redirect.create(UUID.randomUUID(), p("a"), p("b"), NOW);

        assertThat(redirect.statusCode()).isEqualTo(301);
        assertThat(redirect.hits()).isZero();
        assertThat(redirect.lastHitAt()).isNull();
        assertThat(redirect.createdAt()).isEqualTo(NOW);
        assertThat(redirect.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void finalTarget_targetIsNoSource_isTheTarget() {
        assertThat(follow(p("a"), p("b"))).isEqualTo(p("b"));
    }

    @Test
    void finalTarget_targetIsASource_followsToTheFinalPath() {
        table.put(p("b"), p("c"));
        table.put(p("c"), p("d"));

        assertThat(follow(p("a"), p("b"))).isEqualTo(p("d"));
    }

    @Test
    void finalTarget_chainLeadsBackToTheSource_isALoop() {
        table.put(p("b"), p("a"));

        assertThatThrownBy(() -> follow(p("a"), p("b"))).isInstanceOf(RedirectLoopException.class);
        assertThatThrownBy(() -> follow(p("a"), p("a"))).isInstanceOf(RedirectLoopException.class);
    }

    @Test
    void finalTarget_cycleElsewhere_isALoopAfterTheHopLimit() {
        table.put(p("b"), p("c"));
        table.put(p("c"), p("b"));

        assertThatThrownBy(() -> follow(p("a"), p("b"))).isInstanceOf(RedirectLoopException.class);
    }

    @Test
    void retarget_newPath_changesTheTarget() {
        var redirect = Redirect.create(UUID.randomUUID(), p("a"), p("b"), NOW);
        var later = NOW.plusSeconds(60);

        assertThat(redirect.retarget(p("c"), later)).isTrue();
        assertThat(redirect.to()).isEqualTo(p("c"));
        assertThat(redirect.updatedAt()).isEqualTo(later);
    }

    @Test
    void retarget_sameTarget_changesNothing() {
        var redirect = Redirect.create(UUID.randomUUID(), p("a"), p("b"), NOW);

        assertThat(redirect.retarget(p("b"), NOW.plusSeconds(60))).isFalse();
        assertThat(redirect.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void retarget_toItsOwnSource_isALoop() {
        var redirect = Redirect.create(UUID.randomUUID(), p("a"), p("b"), NOW);

        assertThatThrownBy(() -> redirect.retarget(p("a"), NOW)).isInstanceOf(RedirectLoopException.class);
        assertThat(redirect.to()).isEqualTo(p("b"));
    }
}
