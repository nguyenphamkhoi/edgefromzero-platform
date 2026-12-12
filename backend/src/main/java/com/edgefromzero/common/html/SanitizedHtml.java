package com.edgefromzero.common.html;

import java.util.Objects;

/**
 * The result of {@link HtmlSanitizer#sanitize}: the HTML that may be stored in a {@code *_html} column, and its plain
 * text for the {@code *_text} column (search, reading time).
 */
public record SanitizedHtml(String html, String text) {

    public SanitizedHtml {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(text, "text");
    }
}
