package com.edgefromzero.content.post.domain;

/** A Post's fields break a rule of the old blog's frontmatter schema; answered as {@code 400 VALIDATION_FAILED}. */
public class PostRejectedException extends RuntimeException {

    public PostRejectedException(String message) {
        super(message);
    }
}
