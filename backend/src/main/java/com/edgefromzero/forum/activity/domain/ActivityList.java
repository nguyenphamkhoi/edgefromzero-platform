package com.edgefromzero.forum.activity.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The lists of a Member's Forum activity on their profile (FRM-13): their Threads, their Replies, their Accepted answers,
 * and their posts that received Reactions.
 */
public enum ActivityList {
    THREADS,
    REPLIES,
    ACCEPTED,
    REACTED;

    /** The list named by the API's {@code kind}; empty for an unknown name. */
    public static Optional<ActivityList> fromParam(String name) {
        return Arrays.stream(values()).filter(list -> list.name().equals(name)).findFirst();
    }
}
