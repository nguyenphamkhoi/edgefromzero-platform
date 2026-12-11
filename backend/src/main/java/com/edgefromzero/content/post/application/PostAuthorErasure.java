package com.edgefromzero.content.post.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The content part of an account deletion (IDN-13, Phase 2 decision 33): the Posts stay and lose their Author, shown as
 * the site. Runs in the subscriber's transaction with its inbox row, so a second delivery does nothing more.
 */
@Service
public class PostAuthorErasure {

    private final PostStore posts;

    public PostAuthorErasure(PostStore posts) {
        this.posts = posts;
    }

    @Transactional
    public int eraseAuthor(UUID userId) {
        return posts.clearAuthor(userId);
    }
}
