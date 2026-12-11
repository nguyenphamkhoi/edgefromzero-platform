package com.edgefromzero.notification.digest.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * The lines of one digest (NTF-05): the Member's unread notifications first (at most {@link #MAX_NOTIFICATIONS}, then
 * a line to the notifications page), then the new Posts (the newest {@link #MAX_POSTS}, then "and N more" to the blog).
 * Every link becomes absolute on the site's address.
 */
public final class DigestItems {

    public static final int MAX_NOTIFICATIONS = 20;
    public static final int MAX_POSTS = 10;
    static final String NOTIFICATIONS_PATH = "/account/notifications";
    static final String POSTS_PATH = "/posts/";

    private DigestItems() {}

    /**
     * @param notifications up to {@link #MAX_NOTIFICATIONS} + 1 unread rows, newest first (one more than shown tells
     *     that there are more)
     * @param posts the newest Posts of the period, title and path, newest first
     * @param totalPosts how many Posts were published in the period
     */
    public static List<DigestItem> of(
            String siteUrl, List<DigestItem> notifications, List<DigestItem> posts, long totalPosts) {
        var items = new ArrayList<DigestItem>();
        notifications.stream()
                .limit(MAX_NOTIFICATIONS)
                .forEach(line -> items.add(new DigestItem(line.title(), siteUrl + line.link())));
        if (notifications.size() > MAX_NOTIFICATIONS) {
            items.add(new DigestItem("More unread notifications", siteUrl + NOTIFICATIONS_PATH));
        }
        var shown = posts.stream().limit(MAX_POSTS).toList();
        shown.forEach(post -> items.add(new DigestItem("New post: " + post.title(), siteUrl + post.link())));
        var more = totalPosts - shown.size();
        if (more > 0 && !shown.isEmpty()) {
            items.add(new DigestItem(
                    "And " + more + (more == 1 ? " more new post" : " more new posts"), siteUrl + POSTS_PATH));
        }
        return List.copyOf(items);
    }
}
