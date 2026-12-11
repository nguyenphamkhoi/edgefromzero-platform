package com.edgefromzero.forum.reaction.domain;

import java.util.Arrays;
import java.util.Optional;

/** The five fixed signs of a Reaction (FRM-06): 👍 ❤️ 🎯 💡 😂, stored and sent by their lower-case code. */
public enum ReactionKind {
    THUMBS_UP("thumbs_up"),
    HEART("heart"),
    TARGET("target"),
    BULB("bulb"),
    LAUGH("laugh");

    private final String code;

    ReactionKind(String code) {
        this.code = code;
    }

    /** The code of the API and of the {@code kind} column. */
    public String code() {
        return code;
    }

    /** The kind with this code; empty for an unknown code. */
    public static Optional<ReactionKind> fromCode(String code) {
        return Arrays.stream(values()).filter(kind -> kind.code.equals(code)).findFirst();
    }
}
