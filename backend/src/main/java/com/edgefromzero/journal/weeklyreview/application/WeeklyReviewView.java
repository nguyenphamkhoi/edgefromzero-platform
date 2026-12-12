package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import java.util.Map;
import java.util.UUID;

/**
 * A Weekly review as its owner reads it, with the links of its best and worst Trade as they are now ({@code links}
 * lacks a Trade deleted since the snapshot).
 */
public record WeeklyReviewView(WeeklyReview review, Map<UUID, TradeLink> links) {

    public WeeklyReviewView {
        links = Map.copyOf(links);
    }
}
