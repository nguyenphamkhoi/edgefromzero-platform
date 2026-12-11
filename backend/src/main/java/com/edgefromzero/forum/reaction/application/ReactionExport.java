package com.edgefromzero.forum.reaction.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's Reactions for their data export (IDN-12, decision 33): the post, the kind and when. */
@Service
public class ReactionExport {

    private final ReactionStore reactions;

    public ReactionExport(ReactionStore reactions) {
        this.reactions = reactions;
    }

    @Transactional(readOnly = true)
    public List<ReactionStore.ExportedReaction> reactionsOf(UUID userId) {
        return reactions.reactedBy(userId);
    }
}
