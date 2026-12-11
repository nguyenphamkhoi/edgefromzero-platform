package com.edgefromzero.content.post.domain;

/** An edit of a Post that is In review or Scheduled (CMS-02); answered as {@code 409 POST_NOT_EDITABLE}. */
public class PostNotEditableException extends RuntimeException {

    public PostNotEditableException(PostStatus status) {
        super("A post in status " + status + " cannot be edited.");
    }
}
