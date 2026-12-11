package com.edgefromzero.journal.setup.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SetupTest {

    private static final Instant CREATED = Instant.parse("2026-12-13T08:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-13T09:30:00Z");

    private static SetupDetails details(String name, List<String> rules) {
        return SetupDetails.of(name, null, List.of("H1"), rules, List.of());
    }

    @Test
    void create_newSetup_isActiveAtVersionZero() {
        var owner = UUID.randomUUID();

        var setup = Setup.create(UUID.randomUUID(), owner, details("Pullback", List.of("a")), CREATED);

        assertThat(setup.userId()).isEqualTo(owner);
        assertThat(setup.active()).isTrue();
        assertThat(setup.version()).isZero();
        assertThat(setup.createdAt()).isEqualTo(CREATED);
        assertThat(setup.updatedAt()).isEqualTo(CREATED);
    }

    @Test
    void edit_reorderedRulesAndRetired_replacesFieldsAndTime() {
        var setup = Setup.create(UUID.randomUUID(), UUID.randomUUID(), details("Pullback", List.of("a", "b")), CREATED);

        var changed = setup.edit(details("Pullback", List.of("b", "a")), false, LATER);

        assertThat(changed).isTrue();
        assertThat(setup.details().rules()).containsExactly("b", "a");
        assertThat(setup.active()).isFalse();
        assertThat(setup.updatedAt()).isEqualTo(LATER);
    }

    @Test
    void edit_retiredMadeActiveAgain_isAChange() {
        var setup = new Setup(
                UUID.randomUUID(), UUID.randomUUID(), details("Pullback", List.of()), false, CREATED, CREATED, 3);

        assertThat(setup.edit(details("Pullback", List.of()), true, LATER)).isTrue();
        assertThat(setup.active()).isTrue();
    }

    @Test
    void edit_sameFieldsAndFlag_changesNothing() {
        var setup = Setup.create(UUID.randomUUID(), UUID.randomUUID(), details("Pullback", List.of("a")), CREATED);

        var changed = setup.edit(details(" Pullback ", List.of(" a ")), true, LATER);

        assertThat(changed).isFalse();
        assertThat(setup.updatedAt()).isEqualTo(CREATED);
    }

    @Test
    void stored_afterUpdate_raisesTheVersion() {
        var setup = Setup.create(UUID.randomUUID(), UUID.randomUUID(), details("Pullback", List.of()), CREATED);

        setup.stored();

        assertThat(setup.version()).isEqualTo(1);
    }
}
