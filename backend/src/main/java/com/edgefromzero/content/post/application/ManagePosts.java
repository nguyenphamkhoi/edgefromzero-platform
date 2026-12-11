package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.common.storage.Area;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.post.domain.BodyImages;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostNotEditableException;
import com.edgefromzero.content.post.domain.PostRejectedException;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.Slugs;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.content.topic.domain.TopicName;
import com.edgefromzero.content.view.application.ViewStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-01: an Author creates, edits, reads and lists their own Posts; a holder of {@code POST_PUBLISH} reaches every Post.
 * Another Author's Post answers {@code 404}, as an unknown one does. The body goes through the POST policy of the HTML
 * sanitizer on every write; reads never sanitize again. No audit entry and no event (CMS-01 section 4).
 */
@Service
public class ManagePosts {

    public static final int MAX_SIZE = 100;
    static final int MAX_QUERY = 100;
    /** The module prefix of a Post image key and so of a Cover: {@code public/content/<yyyy>/<uuid>.<ext>} (CMS-07). */
    static final String KEY_PREFIX = "content";
    /** How many {@code -n} suffixes are tried before the clash is answered as taken. */
    private static final int MAX_SLUG_CANDIDATES = 1000;

    private final PostStore posts;
    private final TopicStore topics;
    private final HtmlSanitizer sanitizer;
    private final MemberDirectory members;
    private final PostRevisionHook revisions;
    private final PostRevisionStore revisionStore;
    private final PostImageStore images;
    private final ViewStore views;
    private final Clock clock;

    public ManagePosts(
            PostStore posts,
            TopicStore topics,
            HtmlSanitizer sanitizer,
            MemberDirectory members,
            PostRevisionHook revisions,
            PostRevisionStore revisionStore,
            PostImageStore images,
            ViewStore views,
            Clock clock) {
        this.posts = posts;
        this.topics = topics;
        this.sanitizer = sanitizer;
        this.members = members;
        this.revisions = revisions;
        this.revisionStore = revisionStore;
        this.images = images;
        this.views = views;
        this.clock = clock;
    }

    /** A new Draft owned by the editor; the Slug from the title, {@code -2}, {@code -3} … on a clash. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public PostView createPost(Editor editor, PostCommand command) {
        var input = validate(command);
        var now = clock.instant();
        var slug = freeSlug(input.slugBase(), null);
        var post = Post.draft(Ids.newId(), editor.id(), slug, input.content(), input.body(), now);
        var actor = editor.id().toString();
        try {
            posts.insert(post, actor);
        } catch (SlugTakenException taken) {
            throw slugTaken();
        }
        linkTopics(post, input.topics(), actor);
        attachImages(post, actor);
        return view(post);
    }

    /**
     * Replaces the Post's fields when {@code version} is the stored one; the Slug follows a changed title while it is not
     * frozen. Two edits with one version: one wins, the other is {@code 409 POST_VERSION_CONFLICT}. An In review or
     * Scheduled Post is {@code 409 POST_NOT_EDITABLE} (CMS-02); an edit of a Published Post is live at once, sets
     * {@code updated_content_at} and is handed to the revision hook.
     */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public PostView editPost(Editor editor, UUID postId, long version, PostCommand command) {
        var post = reachable(editor, postId);
        var input = validate(command);
        edit(editor, post, version, input);
        if (post.status() == PostStatus.PUBLISHED) {
            revisions.onPublishedEdit(post, editor.id());
        }
        return view(post);
    }

    /**
     * CMS-03: copies a Revision's title, Excerpt and body into the Post as a new change, through the same edit (the body
     * sanitized again, the Slug rule unchanged; the other fields and Topics stay), and writes a {@code RESTORE}
     * Revision. Allowed in Draft, Unpublished and Published (a live edit there); In review or Scheduled is
     * {@code 409 POST_NOT_EDITABLE}, an old {@code version} {@code 409 POST_VERSION_CONFLICT}, an unknown number
     * {@code 404}.
     */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public PostView restorePostRevision(Editor editor, UUID postId, int number, long version) {
        var post = reachable(editor, postId);
        var revision = revisionStore.find(postId, number).orElseThrow(PostRevisions::notFound);
        var content = post.content();
        var names = topics.topicsOf(List.of(post.id())).getOrDefault(post.id(), List.of()).stream()
                .map(Topic::name)
                .toList();
        var input = validate(new PostCommand(
                revision.title(),
                revision.excerpt(),
                content.kind().value(),
                content.errorText(),
                revision.bodyHtml(),
                names,
                content.coverKey(),
                content.coverAlt(),
                content.youtubeId(),
                content.repoRef()));
        edit(editor, post, version, input);
        revisions.onRestored(post, editor.id());
        return view(post);
    }

    /** The edit shared by {@link #editPost} and {@link #restorePostRevision}: checks, writes and links the Topics. */
    private void edit(Editor editor, Post post, long version, Input input) {
        if (post.version() != version) {
            throw versionConflict();
        }
        if (post.status() == PostStatus.PUBLISHED
                && BodyImages.altMissing(input.body().html())) {
            throw altMissing();
        }
        var now = clock.instant();
        var newSlug = post.slugFollows(input.content().title()) ? freeSlug(input.slugBase(), post.id()) : null;
        try {
            post.edit(input.content(), input.body(), newSlug, now);
        } catch (PostNotEditableException notEditable) {
            throw new BusinessException(
                    PostErrorCode.POST_NOT_EDITABLE, "A post in review or scheduled cannot be edited.");
        }
        var actor = editor.id().toString();
        boolean written;
        try {
            written = posts.update(post, version, actor);
        } catch (SlugTakenException taken) {
            throw slugTaken();
        }
        if (!written) {
            throw versionConflict();
        }
        post.stored();
        linkTopics(post, input.topics(), actor);
        attachImages(post, actor);
    }

    /** CMS-07: the Post images its body and Cover refer to get its id (those no Post holds yet). */
    private void attachImages(Post post, String actor) {
        var keys = new LinkedHashSet<>(BodyImages.keys(post.body().html()));
        if (post.content().coverKey() != null) {
            keys.add(post.content().coverKey());
        }
        if (!keys.isEmpty()) {
            images.attach(post.id(), keys, actor, clock.instant());
        }
    }

    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public PostView findPost(Editor editor, UUID postId) {
        return view(reachable(editor, postId));
    }

    /**
     * The staff list: {@code scope} {@code mine} (default) or {@code all} (needs {@code POST_PUBLISH}), an optional
     * status and title text (case-insensitive), newest {@code updated_at} first. Topics, Authors and Views (CMS-13) are
     * read once per page.
     */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public PostPage searchStaffPosts(Editor editor, String scope, String status, String q, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 100.");
        }
        var all =
                switch (scope == null ? "mine" : scope) {
                    case "mine" -> false;
                    case "all" -> true;
                    default -> throw invalid("scope must be mine or all.");
                };
        if (all && !editor.seesAll()) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this.");
        }
        var text = q == null || q.isBlank() ? null : q.strip();
        if (text != null && text.length() > MAX_QUERY) {
            throw invalid("q must be at most 100 characters.");
        }
        var filter = new PostStore.Filter(all ? null : editor.id(), status(status), text);
        var found = posts.search(filter, page, size);
        var ids = found.stream().map(Post::id).toList();
        var topicsByPost = topics.topicsOf(ids);
        var authors = authorsOf(found);
        var viewsByPost = views.totalsOf(ids);
        var items = found.stream()
                .map(post -> PostViews.listItem(
                        post, topicsByPost.get(post.id()), authors, viewsByPost.getOrDefault(post.id(), 0L)))
                .toList();
        return new PostPage(items, page, size, posts.count(filter));
    }

    /** The checked request; {@code slugBase} is the title's slug, the first candidate when a Slug is needed. */
    private record Input(PostContent content, PostBody body, List<TopicName> topics, String slugBase) {}

    private Input validate(PostCommand command) {
        try {
            var content = PostContent.of(
                    command.title(),
                    command.excerpt(),
                    command.kind(),
                    command.errorText(),
                    command.youtubeId(),
                    command.repoRef(),
                    command.coverKey(),
                    command.coverAlt());
            if (content.coverKey() != null) {
                checkCoverKey(content.coverKey());
            }
            BodyImages.requireOnlyPostImages(command.bodyHtml());
            var slugBase = Slugs.ofTitle(content.title());
            var names = TopicName.forPost(command.topics());
            var clean = sanitizer.sanitize(command.bodyHtml(), SanitizerPolicy.POST);
            return new Input(content, new PostBody(clean.html(), clean.text()), names, slugBase);
        } catch (PostRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
    }

    /** Only a key under {@code public/content/} of an uploaded Post image (CMS-07: the row exists). */
    private void checkCoverKey(String key) {
        if (StorageKey.parse(key, KEY_PREFIX).area() != Area.PUBLIC) {
            throw new BusinessException(StorageErrorCode.STORAGE_KEY_INVALID, "The storage key is not valid.");
        }
        if (!images.exists(key)) {
            throw invalid("coverKey must be an uploaded post image.");
        }
    }

    /**
     * The first free candidate of {@code base}; {@code exceptPostId} keeps a Post's own Slug free for it. A Redirect's
     * source counts as taken (CMS-06).
     */
    private String freeSlug(String base, UUID exceptPostId) {
        for (int n = 1; n <= MAX_SLUG_CANDIDATES; n++) {
            var candidate = Slugs.candidate(base, n);
            if (!posts.slugUnavailable(candidate, exceptPostId)) {
                return candidate;
            }
        }
        throw slugTaken();
    }

    private void linkTopics(Post post, List<TopicName> names, String actor) {
        var now = clock.instant();
        var found = topics.findOrCreate(names, actor, now);
        topics.replaceForPost(post.id(), found.stream().map(Topic::id).toList(), now);
    }

    private Post reachable(Editor editor, UUID postId) {
        return posts.findById(postId)
                .filter(post -> post.reachableBy(editor.id(), editor.seesAll()))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
    }

    private PostView view(Post post) {
        var postTopics = topics.topicsOf(List.of(post.id())).get(post.id());
        var comment = post.status() == PostStatus.DRAFT
                ? revisionStore.newestSubmitComment(post.id()).orElse(null)
                : null;
        return PostViews.full(post, postTopics, authorsOf(List.of(post)), comment);
    }

    /** One batched directory call for the Authors of a page (ARCHITECTURE B4). */
    private Map<UUID, MemberDirectory.Member> authorsOf(List<Post> page) {
        var ids = new HashSet<UUID>();
        page.stream().map(Post::authorId).filter(Objects::nonNull).forEach(ids::add);
        return ids.isEmpty() ? Map.of() : members.find(ids);
    }

    private static PostStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PostStatus.valueOf(value);
        } catch (IllegalArgumentException unknown) {
            throw invalid("status must be one of DRAFT, IN_REVIEW, SCHEDULED, PUBLISHED, UNPUBLISHED.");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    static BusinessException altMissing() {
        return new BusinessException(
                PostErrorCode.POST_IMAGE_ALT_MISSING, "Every image in the post needs alt text before this step.");
    }

    private static BusinessException slugTaken() {
        return new BusinessException(PostErrorCode.SLUG_TAKEN, "Another post holds this slug; save again.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                PostErrorCode.POST_VERSION_CONFLICT, "The post changed since you opened it; reload it and edit again.");
    }
}
