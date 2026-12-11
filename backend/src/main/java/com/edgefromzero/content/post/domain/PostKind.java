package com.edgefromzero.content.post.domain;

import java.util.Arrays;

/** What sort of Post it is (GLOSSARY: Kind); stored and shown as {@link #value()}. */
public enum PostKind {
    ARTICLE("article"),
    SHOW_NOTES("show-notes"),
    GOTCHA("gotcha");

    private final String value;

    PostKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** The kind of a stored or requested value; anything else is refused. */
    public static PostKind of(String value) {
        return Arrays.stream(values())
                .filter(kind -> kind.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new PostRejectedException("kind must be article, show-notes or gotcha."));
    }
}
