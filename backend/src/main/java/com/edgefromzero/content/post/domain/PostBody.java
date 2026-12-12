package com.edgefromzero.content.post.domain;

import java.util.Objects;

/** A Post's sanitized HTML and its plain text; built only from the output of the HTML sanitizer. */
public record PostBody(String html, String text) {

    public PostBody {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(text, "text");
    }
}
