package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-05: every visitor browses the Published Posts of one Topic and the Gotchas list, newest {@code published_at}
 * first, with CMS-12's paging ({@code page} from 0, {@code size} 1–100, else {@code 400}). A Topic none of whose Posts
 * is Published is not found, as an unknown one is, so the name of a Draft's Topic never leaks. A page reads the Posts,
 * their count and (on the Topic page) their Topics once each; neither list shows an Author.
 */
@Service
public class BrowsePublicPosts {

    private final PostStore posts;
    private final TopicStore topics;

    public BrowsePublicPosts(PostStore posts, TopicStore topics) {
        this.posts = posts;
        this.topics = topics;
    }

    /** The Topic's Published Posts; {@code 404 NOT_FOUND} for an unknown Topic or one with no Published Post. */
    @Transactional(readOnly = true)
    public TopicPostPage listTopicPosts(String slug, int page, int size) {
        checkPaging(page, size);
        var topic = topics.findBySlug(slug).orElseThrow(BrowsePublicPosts::topicNotFound);
        var total = posts.countPublishedInTopic(topic.id());
        if (total == 0) {
            throw topicNotFound();
        }
        var found = posts.publishedInTopic(topic.id(), page, size);
        var topicsByPost = found.isEmpty()
                ? Map.<UUID, List<Topic>>of()
                : topics.topicsOf(found.stream().map(Post::id).toList());
        var items = found.stream()
                .map(post -> ReadPublicPosts.summary(post, topicsByPost.getOrDefault(post.id(), List.of())))
                .toList();
        return new TopicPostPage(new TopicView(topic.slug(), topic.name()), items, page, size, total);
    }

    /** The Published Gotchas, each titled with its Error text. */
    @Transactional(readOnly = true)
    public GotchaPage listGotchas(int page, int size) {
        checkPaging(page, size);
        var items = posts.publishedGotchas(page, size).stream()
                .map(post -> new GotchaEntry(
                        post.slug(), post.content().errorText(), post.content().excerpt(), post.publishedAt()))
                .toList();
        return new GotchaPage(items, page, size, posts.countPublishedGotchas());
    }

    private static void checkPaging(int page, int size) {
        if (page < 0 || size < 1 || size > ReadPublicPosts.MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
    }

    private static BusinessException topicNotFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Topic not found.");
    }
}
