package com.edgefromzero.forum.reaction.domain;

/** A Member reacted to their own post; answered as {@code 409 OWN_POST_REACTION}. */
public class OwnPostReactionException extends RuntimeException {

    public OwnPostReactionException() {
        super("You cannot react to your own post.");
    }
}
