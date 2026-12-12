package com.edgefromzero.forum.activity.application;

import com.edgefromzero.forum.reaction.application.ReactionCounts;

/** The counts of a Member's public profile (FRM-13): no Visit data and no Reports. */
public record MemberForumSummary(
        long threads, long replies, ReactionsReceived reactionsReceived, long acceptedAnswers) {

    /** The Reactions on the Member's visible posts: the total and the number of each kind. */
    public record ReactionsReceived(long total, ReactionCounts byKind) {}
}
