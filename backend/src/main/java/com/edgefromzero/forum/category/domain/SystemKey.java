package com.edgefromzero.forum.category.domain;

/** The Categories the platform itself needs (System categories); each exists at most once and is never deleted. */
public enum SystemKey {
    /** "Blog discussions": the Discussion thread of every published Post (seeded by FRM-01, filled by CMS-08). */
    BLOG_DISCUSSIONS,
    /** "Trade reviews" (Phase 3, JRN-15). */
    TRADE_REVIEWS
}
