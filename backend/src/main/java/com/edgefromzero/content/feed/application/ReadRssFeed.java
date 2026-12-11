package com.edgefromzero.content.feed.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.content.feed.domain.RssDocument;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-10 (ADR 0014): the RSS 2.0 feed of the {@value #SIZE} newest Published Posts, for every visitor. A Draft, In review,
 * Scheduled or Unpublished Post is never in it. One query reads the Posts and one their Topics; the channel's title and
 * description are the site settings (ADM-05).
 */
@Service
public class ReadRssFeed {

    public static final int SIZE = 30;

    private final PostStore posts;
    private final TopicStore topics;
    private final SiteSettings settings;
    private final String publicUrl;

    public ReadRssFeed(
            PostStore posts,
            TopicStore topics,
            SiteSettings settings,
            @Value("${platform.public-url}") String publicUrl) {
        this.posts = posts;
        this.topics = topics;
        this.settings = settings;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** The UTF-8 RSS document; an empty blog gives a channel without items. */
    @Transactional(readOnly = true)
    public byte[] viewRssFeed() {
        var found = posts.published(0, SIZE);
        var topicsByPost = found.isEmpty()
                ? Map.<UUID, List<Topic>>of()
                : topics.topicsOf(found.stream().map(Post::id).toList());
        var items = found.stream()
                .map(post -> item(post, topicsByPost.getOrDefault(post.id(), List.of())))
                .toList();
        return RssDocument.write(channel(), items);
    }

    /** The description falls back to the site name while the setting is blank, so the required element has text. */
    private RssDocument.Channel channel() {
        var name = settings.get(SiteSettingKeys.SITE_NAME);
        var description = settings.get(SiteSettingKeys.SITE_DESCRIPTION);
        return new RssDocument.Channel(
                name,
                description == null || description.isBlank() ? name : description,
                publicUrl + "/",
                publicUrl + "/rss.xml");
    }

    private RssDocument.Item item(Post post, List<Topic> postTopics) {
        var content = post.content();
        return new RssDocument.Item(
                content.displayTitle(),
                publicUrl + "/posts/" + post.slug() + "/",
                post.publishedAt(),
                content.excerpt(),
                postTopics.stream().map(Topic::name).toList());
    }
}
