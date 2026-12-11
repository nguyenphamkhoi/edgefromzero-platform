package com.edgefromzero.content.post.domain;

/**
 * A workflow action that is not allowed from the Post's status (CMS-02 section 2); answered as
 * {@code 409 POST_TRANSITION_INVALID}.
 */
public class PostTransitionException extends RuntimeException {

    private final transient PostStatus from;
    private final String action;

    public PostTransitionException(PostStatus from, String action) {
        super("A post in status " + from + " cannot be " + action + ".");
        this.from = from;
        this.action = action;
    }

    public PostStatus from() {
        return from;
    }

    public String action() {
        return action;
    }
}
