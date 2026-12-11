package com.edgefromzero.forum.reaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReactionTest {

    @Test
    void on_anotherMembersPost_isTheReaction() {
        var post = UUID.randomUUID();
        var member = UUID.randomUUID();

        var reaction = Reaction.on(ReactionTarget.REPLY, post, UUID.randomUUID(), member, ReactionKind.BULB);

        assertThat(reaction).isEqualTo(new Reaction(ReactionTarget.REPLY, post, member, ReactionKind.BULB));
    }

    @Test
    void on_ownPost_isRefused() {
        var member = UUID.randomUUID();

        assertThatThrownBy(
                        () -> Reaction.on(ReactionTarget.THREAD, UUID.randomUUID(), member, member, ReactionKind.HEART))
                .isInstanceOf(OwnPostReactionException.class);
    }

    @Test
    void on_systemThreadWithoutAuthor_isAllowed() {
        assertThat(Reaction.on(ReactionTarget.THREAD, UUID.randomUUID(), null, UUID.randomUUID(), ReactionKind.LAUGH)
                        .kind())
                .isEqualTo(ReactionKind.LAUGH);
    }

    @Test
    void fromCode_theFiveCodes_roundTrip_unknownIsEmpty() {
        assertThat(Arrays.stream(ReactionKind.values()).map(ReactionKind::code))
                .containsExactly("thumbs_up", "heart", "target", "bulb", "laugh");
        for (var kind : ReactionKind.values()) {
            assertThat(ReactionKind.fromCode(kind.code())).contains(kind);
        }
        assertThat(ReactionKind.fromCode("THUMBS_UP")).isEmpty();
        assertThat(ReactionKind.fromCode(null)).isEmpty();
    }
}
