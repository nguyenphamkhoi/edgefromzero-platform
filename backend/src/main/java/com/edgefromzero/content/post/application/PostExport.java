package com.edgefromzero.content.post.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's Posts for their data export (IDN-12, decision 33): title, Excerpt, body, status and dates, each with its
 * Revisions (CMS-03). Two reads, whatever the number of Posts.
 */
@Service
public class PostExport {

    private final PostStore posts;
    private final PostRevisionStore revisions;

    public PostExport(PostStore posts, PostRevisionStore revisions) {
        this.posts = posts;
        this.revisions = revisions;
    }

    @Transactional(readOnly = true)
    public List<PostStore.ExportedPost> postsOf(UUID userId) {
        var byPost = revisions.ofAuthor(userId);
        return posts.authoredBy(userId).stream()
                .map(post -> post.withRevisions(byPost.getOrDefault(post.id(), List.of())))
                .toList();
    }
}
