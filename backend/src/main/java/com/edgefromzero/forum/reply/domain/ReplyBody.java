package com.edgefromzero.forum.reply.domain;

/**
 * A Reply's body: HTML already cleaned by the FORUM policy (which also limits it to 50 000 characters and checks the quote
 * blocks) with its plain text, which must hold at least one character that is not white space.
 */
public record ReplyBody(String html, String text) {

    /** Checks the text; {@code html} and {@code text} come from the sanitizer. */
    public static ReplyBody of(String html, String text) {
        if (html == null || text == null || text.isBlank()) {
            throw new ReplyRejectedException("bodyHtml must hold some text.");
        }
        return new ReplyBody(html, text);
    }
}
