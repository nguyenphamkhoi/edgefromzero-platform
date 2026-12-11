package com.edgefromzero.content.post.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's Posts for their data export (IDN-12, decision 33): title, Excerpt, body, status and dates. */
@Service
public class PostExport {

    private final PostStore posts;

    public PostExport(PostStore posts) {
        this.posts = posts;
    }

    @Transactional(readOnly = true)
    public List<PostStore.ExportedPost> postsOf(UUID userId) {
        return posts.authoredBy(userId);
    }
}
