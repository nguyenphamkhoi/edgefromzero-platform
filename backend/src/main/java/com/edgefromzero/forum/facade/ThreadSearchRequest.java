package com.edgefromzero.forum.facade;

import org.springframework.lang.Nullable;

/**
 * What a visitor searches the forum for (CMS-09) and how the hits are narrowed (FRM-11, plan decision 50). The filters
 * combine with AND and with the text query; an unknown Category or Tag slug matches no Thread.
 *
 * @param q the visitor's text, trimmed, 2 to 100 characters (checked by the caller)
 * @param categorySlug only the Threads of this Category; {@code null} for every Category
 * @param tagSlug only the Threads carrying this Tag; {@code null} for no Tag filter
 * @param solved how the Solved state narrows or orders the hits
 */
public record ThreadSearchRequest(
        String q, @Nullable String categorySlug, @Nullable String tagSlug, Solved solved) {

    /** The Solved mode of a search (plan decision 50). */
    public enum Solved {
        /** Every matching Thread, by rank. */
        ANY,
        /** Only Threads with an Accepted answer. */
        ONLY,
        /** Every matching Thread, the Solved ones first, each group by rank. */
        FIRST
    }
}
