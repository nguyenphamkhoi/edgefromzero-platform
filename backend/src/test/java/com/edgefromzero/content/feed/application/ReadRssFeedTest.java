package com.edgefromzero.content.feed.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.topic.FakeTopicStore;
import com.edgefromzero.content.topic.domain.TopicName;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class ReadRssFeedTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore store;
    private FakeTopicStore topics;
    private FakeSiteSettings settings;
    private ReadRssFeed feed;

    @BeforeEach
    void setUp() {
        store = new FakePostStore();
        topics = new FakeTopicStore();
        settings = new FakeSiteSettings();
        feed = new ReadRssFeed(store, topics, settings, "https://edgefromzero.dev/");
    }

    private void post(String slug, PostStatus status, int minute, PostContent content, List<String> topicNames) {
        var published = status == PostStatus.PUBLISHED ? T0.plus(Duration.ofMinutes(minute)) : null;
        var post = new Post(
                UUID.randomUUID(),
                slug,
                content,
                new PostBody("<p>Words</p>", "Words"),
                status,
                null,
                published,
                status == PostStatus.SCHEDULED ? T0.plus(Duration.ofDays(1)) : null,
                published,
                published != null,
                null,
                T0,
                T0,
                1);
        store.put(post);
        if (!topicNames.isEmpty()) {
            var linked = topics.findOrCreate(TopicName.forPost(topicNames), "it", T0);
            topics.replaceForPost(
                    post.id(), linked.stream().map(topic -> topic.id()).toList(), T0);
        }
    }

    private static PostContent article(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    private Element channel() throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(feed.viewRssFeed()));
        return (Element)
                document.getDocumentElement().getElementsByTagName("channel").item(0);
    }

    private static List<Element> items(Element channel) {
        var list = channel.getElementsByTagName("item");
        var result = new ArrayList<Element>();
        for (var i = 0; i < list.getLength(); i++) {
            result.add((Element) list.item(i));
        }
        return result;
    }

    private static String text(Element parent, String name) {
        return parent.getElementsByTagName(name).item(0).getTextContent();
    }

    @Test
    void viewRssFeed_mixedStatuses_listsPublishedNewestFirstWithAbsoluteLinks() throws Exception {
        post("older", PostStatus.PUBLISHED, 1, article("Older"), List.of("Risk", "Python"));
        post("newer", PostStatus.PUBLISHED, 2, article("Newer"), List.of());
        post("draft", PostStatus.DRAFT, 0, article("Draft"), List.of());
        post("review", PostStatus.IN_REVIEW, 0, article("Review"), List.of());
        post("later", PostStatus.SCHEDULED, 0, article("Later"), List.of());
        post("gone", PostStatus.UNPUBLISHED, 0, article("Gone"), List.of());

        var channel = channel();

        var items = items(channel);
        assertThat(items)
                .extracting(item -> text(item, "link"))
                .containsExactly("https://edgefromzero.dev/posts/newer/", "https://edgefromzero.dev/posts/older/");
        assertThat(text(items.get(1), "description")).isEqualTo(EXCERPT);
        var categories = items.get(1).getElementsByTagName("category");
        assertThat(List.of(
                        categories.item(0).getTextContent(), categories.item(1).getTextContent()))
                .containsExactly("Python", "Risk");
        assertThat(text(channel, "lastBuildDate")).isEqualTo("Tue, 01 Dec 2026 10:02:00 GMT");
        assertThat(text(channel, "link")).isEqualTo("https://edgefromzero.dev/");
        assertThat(topics.topicsOfCalls).isEqualTo(1);
    }

    @Test
    void viewRssFeed_gotcha_usesTheErrorTextAsTitle() throws Exception {
        post(
                "ticks",
                PostStatus.PUBLISHED,
                1,
                PostContent.of("Ticks", EXCERPT, "gotcha", "KeyError: 'close'", null, null, null, null),
                List.of());

        assertThat(text(items(channel()).get(0), "title")).isEqualTo("KeyError: 'close'");
    }

    @Test
    void viewRssFeed_31Published_keepsTheNewest30() throws Exception {
        for (var i = 0; i < 31; i++) {
            post("post-" + i, PostStatus.PUBLISHED, i, article("Post " + i), List.of());
        }

        var items = items(channel());

        assertThat(items).hasSize(ReadRssFeed.SIZE);
        assertThat(text(items.get(0), "title")).isEqualTo("Post 30");
        assertThat(text(items.get(29), "title")).isEqualTo("Post 1");
    }

    @Test
    void viewRssFeed_emptyBlog_isAChannelWithoutItemsAndReadsNoTopics() throws Exception {
        var channel = channel();

        assertThat(items(channel)).isEmpty();
        assertThat(text(channel, "title")).isEqualTo("EdgeFromZero");
        assertThat(text(channel, "description")).isEqualTo("EdgeFromZero");
        assertThat(topics.topicsOfCalls).isZero();
    }

    @Test
    void viewRssFeed_siteSettings_nameTheChannel() throws Exception {
        settings.set(SiteSettingKeys.SITE_NAME, "Edge & Zero").set(SiteSettingKeys.SITE_DESCRIPTION, "Trading <code>");

        var channel = channel();

        assertThat(text(channel, "title")).isEqualTo("Edge & Zero");
        assertThat(text(channel, "description")).isEqualTo("Trading <code>");
    }
}
