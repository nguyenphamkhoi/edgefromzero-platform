package com.edgefromzero.content.post.domain;

/** Where a Post stands in the Publishing workflow; CMS-01 creates Drafts only, CMS-02 adds the transitions. */
public enum PostStatus {
    DRAFT,
    IN_REVIEW,
    SCHEDULED,
    PUBLISHED,
    UNPUBLISHED
}
