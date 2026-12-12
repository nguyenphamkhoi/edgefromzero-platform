package com.edgefromzero.journal.mistake.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MistakeTest {

    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-02T00:00:00Z");
    private final UUID owner = UUID.randomUUID();

    private Mistake mistake(String name) {
        return Mistake.create(UUID.randomUUID(), owner, MistakeDetails.of("EXECUTION", name), T0);
    }

    @Test
    void create_isActiveCustomAndUnmerged() {
        var mistake = mistake("Early exit");

        assertThat(mistake.retired()).isFalse();
        assertThat(mistake.isDefault()).isFalse();
        assertThat(mistake.seedKey()).isNull();
        assertThat(mistake.mergedIntoId()).isNull();
        assertThat(mistake.createdAt()).isEqualTo(T0);
        assertThat(mistake.updatedAt()).isEqualTo(T0);
    }

    @Test
    void fromDefault_keepsTheSeedKeyGroupAndName() {
        var entry = DefaultMistakes.ALL.get(0);

        var copy = Mistake.fromDefault(UUID.randomUUID(), owner, entry, T0);

        assertThat(copy.isDefault()).isTrue();
        assertThat(copy.seedKey()).isEqualTo(entry.seedKey());
        assertThat(copy.details().group()).isEqualTo(entry.group());
        assertThat(copy.details().name()).isEqualTo(entry.name());
        assertThat(copy.userId()).isEqualTo(owner);
    }

    @Test
    void edit_changedFields_replacesThemAndTheTime() {
        var mistake = mistake("Early exit");

        var changed = mistake.edit(MistakeDetails.of("PSYCHOLOGY", "Fear exit"), true, T1);

        assertThat(changed).isTrue();
        assertThat(mistake.details().name()).isEqualTo("Fear exit");
        assertThat(mistake.retired()).isTrue();
        assertThat(mistake.updatedAt()).isEqualTo(T1);
    }

    @Test
    void edit_sameFields_changesNothing() {
        var mistake = mistake("Early exit");

        assertThat(mistake.edit(MistakeDetails.of("EXECUTION", "Early exit"), false, T1))
                .isFalse();
        assertThat(mistake.updatedAt()).isEqualTo(T0);
    }

    @Test
    void mergeInto_activeTarget_retiresWithThePointer() {
        var source = mistake("Early exit");
        var target = mistake("Cut winners short");

        source.mergeInto(target, T1);

        assertThat(source.retired()).isTrue();
        assertThat(source.mergedIntoId()).isEqualTo(target.id());
        assertThat(source.updatedAt()).isEqualTo(T1);
    }

    @Test
    void edit_mergedMistakeMadeActive_isRefused_butRenamingItStaysAllowed() {
        var source = mistake("Early exit");
        source.mergeInto(mistake("Cut winners short"), T1);

        assertThatThrownBy(() -> source.edit(MistakeDetails.of("EXECUTION", "Early exit"), false, T1))
                .isInstanceOf(MistakeMergedException.class);
        assertThat(source.edit(MistakeDetails.of("EXECUTION", "Early exit (old)"), true, T1))
                .isTrue();
        assertThat(source.retired()).isTrue();
    }

    @Test
    void mergeInto_itself_retiredSide_orAnotherOwnersTarget_isInvalid() {
        var source = mistake("Early exit");
        var retired = mistake("Old");
        retired.edit(retired.details(), true, T1);
        var foreign = Mistake.create(UUID.randomUUID(), UUID.randomUUID(), MistakeDetails.of("PLAN", "Other"), T0);

        assertThatThrownBy(() -> source.mergeInto(source, T1)).isInstanceOf(MistakeMergeInvalidException.class);
        assertThatThrownBy(() -> source.mergeInto(retired, T1)).isInstanceOf(MistakeMergeInvalidException.class);
        assertThatThrownBy(() -> retired.mergeInto(source, T1)).isInstanceOf(MistakeMergeInvalidException.class);
        assertThatThrownBy(() -> source.mergeInto(foreign, T1)).isInstanceOf(MistakeMergeInvalidException.class);
        assertThat(source.retired()).isFalse();
    }

    @Test
    void defaults_holdFourteenUniqueKeysAndNames_inEveryGroup() {
        var keys = new HashSet<String>();
        var names = new HashSet<String>();
        DefaultMistakes.ALL.forEach(entry -> {
            keys.add(entry.seedKey());
            names.add(entry.name().toLowerCase(java.util.Locale.ROOT));
            MistakeDetails.of(entry.group().name(), entry.name()); // every default passes the name rule
        });

        assertThat(DefaultMistakes.ALL).hasSize(14);
        assertThat(keys).hasSize(14).allSatisfy(key -> assertThat(key.length()).isLessThanOrEqualTo(40));
        assertThat(names).hasSize(14);
        assertThat(DefaultMistakes.ALL.stream().map(DefaultMistake::group).distinct())
                .containsExactlyInAnyOrder(MistakeGroup.values());
    }
}
