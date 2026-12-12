package com.edgefromzero.notification.digest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DigestItemsTest {

    private static final String SITE = "https://site.test";

    private static List<DigestItem> lines(int n) {
        return IntStream.range(0, n)
                .mapToObj(i -> new DigestItem("Reply " + i, "/forum/t/" + i + "/x"))
                .toList();
    }

    @Test
    void of_notificationsThenPosts_absoluteLinksAndPostsPrefixed() {
        var items = DigestItems.of(SITE, lines(2), List.of(new DigestItem("Risk", "/posts/risk/")), 1);

        assertThat(items)
                .containsExactly(
                        new DigestItem("Reply 0", SITE + "/forum/t/0/x"),
                        new DigestItem("Reply 1", SITE + "/forum/t/1/x"),
                        new DigestItem("New post: Risk", SITE + "/posts/risk/"));
    }

    @Test
    void of_moreNotificationsThanShown_endsThemWithALineToTheNotificationsPage() {
        var items = DigestItems.of(SITE, lines(DigestItems.MAX_NOTIFICATIONS + 1), List.of(), 0);

        assertThat(items).hasSize(DigestItems.MAX_NOTIFICATIONS + 1);
        assertThat(items.get(DigestItems.MAX_NOTIFICATIONS))
                .isEqualTo(new DigestItem("More unread notifications", SITE + "/account/notifications"));
    }

    @Test
    void of_morePostsThanShown_addsTheCountOfTheRest() {
        var posts = IntStream.range(0, DigestItems.MAX_POSTS)
                .mapToObj(i -> new DigestItem("Post " + i, "/posts/p" + i + "/"))
                .toList();

        var items = DigestItems.of(SITE, List.of(), posts, 12);

        assertThat(items).hasSize(DigestItems.MAX_POSTS + 1);
        assertThat(items.get(DigestItems.MAX_POSTS))
                .isEqualTo(new DigestItem("And 2 more new posts", SITE + "/posts/"));
        assertThat(DigestItems.of(SITE, List.of(), posts, 11)
                        .get(DigestItems.MAX_POSTS)
                        .title())
                .isEqualTo("And 1 more new post");
    }

    @Test
    void of_nothing_isEmpty() {
        assertThat(DigestItems.of(SITE, List.of(), List.of(), 0)).isEmpty();
    }
}
