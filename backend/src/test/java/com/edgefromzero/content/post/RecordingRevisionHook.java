package com.edgefromzero.content.post;

import com.edgefromzero.content.post.application.PostRevisionHook;
import com.edgefromzero.content.post.domain.Post;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A {@link PostRevisionHook} that records its calls as {@code <method>:<postId>[:<comment>]}, or fails when asked. */
public class RecordingRevisionHook implements PostRevisionHook {

    public final List<String> calls = new ArrayList<>();
    public boolean fail;

    @Override
    public void onSubmitted(Post post, UUID actorId) {
        call("submitted", post.id(), null);
    }

    @Override
    public void onPublishedEdit(Post post, UUID actorId) {
        call("published-edit", post.id(), null);
    }

    @Override
    public void onSentBack(Post post, UUID actorId, String comment) {
        call("sent-back", post.id(), comment);
    }

    @Override
    public void onRestored(Post post, UUID actorId) {
        call("restored", post.id(), null);
    }

    private void call(String method, UUID postId, String comment) {
        if (fail) {
            throw new IllegalStateException("The revision hook failed");
        }
        calls.add(method + ":" + postId + (comment == null ? "" : ":" + comment));
    }
}
