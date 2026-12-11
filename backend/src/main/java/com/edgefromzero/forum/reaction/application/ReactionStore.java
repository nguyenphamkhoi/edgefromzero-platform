package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code forum.reactions}. */
public interface ReactionStore {

    /** Deletes the Reaction; false when there was none. */
    boolean delete(Reaction reaction);

    /** Inserts the Reaction; a row that a concurrent toggle inserted first is left as it is (no error). */
    void insert(Reaction reaction, Instant at);

    /** The number of Reactions per kind of each target, from one grouped query; targets without any are absent. */
    Map<UUID, Map<ReactionKind, Integer>> countsOf(ReactionTarget targetType, Collection<UUID> targetIds);

    /** The kinds {@code userId} put on each target, from one query; targets without any are absent. */
    Map<UUID, Set<ReactionKind>> kindsOf(ReactionTarget targetType, Collection<UUID> targetIds, UUID userId);

    /** Every Reaction the member put, oldest first, for their data export. */
    List<ExportedReaction> reactedBy(UUID userId);

    /**
     * A Reaction in the member's data export: on a Thread's first post ({@code replyNumber} null) or on a Reply.
     * {@code kind} is the API's code.
     */
    record ExportedReaction(
            ReactionTarget targetType,
            long threadNumber,
            @Nullable Integer replyNumber,
            String kind,
            Instant createdAt) {}
}
