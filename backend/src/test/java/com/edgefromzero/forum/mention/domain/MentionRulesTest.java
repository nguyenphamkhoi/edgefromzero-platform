package com.edgefromzero.forum.mention.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MentionRulesTest {

    private final UUID author = UUID.randomUUID();
    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carl = UUID.randomUUID();

    @Test
    void firstKnown_unknownHandlesSkipped_keepsOrderUpToTheRoom() {
        var known = Map.of("ada", ada, "bob", bob, "carl", carl);

        assertThat(MentionRules.firstKnown(List.of("ghost", "bob", "ada", "carl"), known, 2))
                .containsExactly("bob", "ada");
        assertThat(MentionRules.firstKnown(List.of("bob", "bob"), known, 10)).containsExactly("bob");
        assertThat(MentionRules.firstKnown(List.of("ghost"), known, 10)).isEmpty();
    }

    @Test
    void change_newPost_mentionsAllButTheAuthorAndAddsThem() {
        var change = MentionRules.Change.of(List.of(bob, author, ada), author, Set.of());

        assertThat(change.mentioned()).containsExactly(bob, ada);
        assertThat(change.added()).containsExactly(bob, ada);
        assertThat(change.removed()).isEmpty();
    }

    @Test
    void change_edit_addsOnlyTheNewAndRemovesTheDropped() {
        var change = MentionRules.Change.of(List.of(carl, ada), author, Set.of(ada, bob));

        assertThat(change.mentioned()).containsExactly(carl, ada);
        assertThat(change.added()).containsExactly(carl);
        assertThat(change.removed()).containsExactly(bob);
    }

    @Test
    void change_withoutAuthor_isAProgrammingError() {
        assertThatThrownBy(() -> MentionRules.Change.of(List.of(ada), null, Set.of()))
                .isInstanceOf(NullPointerException.class);
    }
}
