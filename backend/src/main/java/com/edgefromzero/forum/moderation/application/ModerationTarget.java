package com.edgefromzero.forum.moderation.application;

import java.util.Objects;
import java.util.UUID;

/** What a hide or restore acts on: a Thread or a Reply, by its id (FRM-12's reports name their targets this way). */
public record ModerationTarget(Kind kind, UUID id) {

    public enum Kind {
        THREAD,
        REPLY
    }

    public ModerationTarget {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
    }

    public static ModerationTarget thread(UUID id) {
        return new ModerationTarget(Kind.THREAD, id);
    }

    public static ModerationTarget reply(UUID id) {
        return new ModerationTarget(Kind.REPLY, id);
    }
}
