package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Reactions that Thread and Reply reads show (FRM-06): the counts of a page from one grouped query, the viewer's own
 * kinds from one more query, none for a guest. Runs in the caller's transaction.
 */
@Component
public class PostReactions {

    private final ReactionStore reactions;

    public PostReactions(ReactionStore reactions) {
        this.reactions = reactions;
    }

    /** The Reactions on a Thread's first post; {@code viewerId} null for a guest. */
    public ReactionsView ofThread(UUID threadId, @Nullable UUID viewerId) {
        return of(ReactionTarget.THREAD, Set.of(threadId), viewerId).getOrDefault(threadId, ReactionsView.none());
    }

    /**
     * The Reactions on each of the Replies; a Reply without any is absent (show {@link ReactionsView#none()}). No query
     * for an empty page.
     */
    public Map<UUID, ReactionsView> ofReplies(Collection<UUID> replyIds, @Nullable UUID viewerId) {
        return of(ReactionTarget.REPLY, replyIds, viewerId);
    }

    private Map<UUID, ReactionsView> of(ReactionTarget type, Collection<UUID> ids, @Nullable UUID viewerId) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        var counts = reactions.countsOf(type, ids);
        var mine = viewerId == null ? Map.<UUID, Set<ReactionKind>>of() : reactions.kindsOf(type, ids, viewerId);
        var views = new HashMap<UUID, ReactionsView>();
        for (var id : ids) {
            var view = ReactionsView.of(counts.getOrDefault(id, Map.of()), mine.getOrDefault(id, Set.of()));
            if (view != ReactionsView.none()) {
                views.put(id, view);
            }
        }
        return views;
    }
}
