package com.edgefromzero.content.post;

import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.SlugTakenException;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostStatus;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** An in-memory {@link PostStore} with the version and unique-slug semantics of the JDBC adapter. */
public class FakePostStore implements PostStore {

    private final Map<UUID, Post> posts = new ConcurrentHashMap<>();
    /** A slug another writer takes between the check and the write: simulates a lost race. */
    public volatile String raceSlug;

    public Post get(UUID id) {
        return copy(posts.get(id));
    }

    public void put(Post post) {
        posts.put(post.id(), copy(post));
    }

    @Override
    public Optional<Post> findById(UUID id) {
        return Optional.ofNullable(posts.get(id)).map(FakePostStore::copy);
    }

    @Override
    public boolean reachableBy(UUID postId, UUID editorId, boolean seesAll) {
        var post = posts.get(postId);
        return post != null && post.reachableBy(editorId, seesAll);
    }

    @Override
    public boolean slugTaken(String slug, UUID exceptPostId) {
        return posts.values().stream().anyMatch(p -> p.slug().equals(slug) && !p.id().equals(exceptPostId));
    }

    /** Redirect sources, as {@code /posts/<slug>/}, that {@link #slugUnavailable} treats as taken. */
    public final Set<String> redirectSources = ConcurrentHashMap.newKeySet();

    @Override
    public boolean slugUnavailable(String slug, UUID exceptPostId) {
        return slugTaken(slug, exceptPostId) || redirectSources.contains("/posts/" + slug + "/");
    }

    @Override
    public void insert(Post post, String actor) {
        checkSlug(post);
        posts.put(post.id(), copy(post));
    }

    @Override
    public boolean update(Post post, long expectedVersion, String actor) {
        var stored = posts.get(post.id());
        if (stored == null || stored.version() != expectedVersion) {
            return false;
        }
        checkSlug(post);
        var copy = copy(post);
        copy.stored();
        posts.put(post.id(), copy);
        return true;
    }

    @Override
    public boolean updateStatus(Post post, long expectedVersion, String actor) {
        var stored = posts.get(post.id());
        if (stored == null || stored.version() != expectedVersion) {
            return false;
        }
        var copy = copy(post);
        copy.stored();
        posts.put(post.id(), copy);
        return true;
    }

    @Override
    public List<UUID> dueScheduled(Instant now, int limit) {
        return posts.values().stream()
                .filter(p ->
                        p.status() == PostStatus.SCHEDULED && !p.scheduledAt().isAfter(now))
                .sorted(Comparator.comparing(Post::scheduledAt))
                .limit(limit)
                .map(Post::id)
                .toList();
    }

    @Override
    public List<Post> search(Filter filter, int page, int size) {
        return matching(filter).skip((long) page * size).limit(size).toList();
    }

    @Override
    public long count(Filter filter) {
        return matching(filter).count();
    }

    /** How often the public reads were asked (CMS-12's fixed number of reads per page). */
    public int publishedCalls;

    @Override
    public List<Post> published(int page, int size) {
        publishedCalls++;
        return posts.values().stream()
                .filter(p -> p.status() == PostStatus.PUBLISHED)
                .sorted(Comparator.comparing(Post::publishedAt)
                        .thenComparing(Post::id)
                        .reversed())
                .skip((long) page * size)
                .limit(size)
                .map(FakePostStore::copy)
                .toList();
    }

    @Override
    public long countPublished() {
        publishedCalls++;
        return posts.values().stream()
                .filter(p -> p.status() == PostStatus.PUBLISHED)
                .count();
    }

    @Override
    public Optional<Post> findPublishedBySlug(String slug) {
        return posts.values().stream()
                .filter(p -> p.status() == PostStatus.PUBLISHED && p.slug().equals(slug))
                .findFirst()
                .map(FakePostStore::copy);
    }

    @Override
    public int clearAuthor(UUID userId) {
        var changed = 0;
        for (var post : List.copyOf(posts.values())) {
            if (userId.equals(post.authorId())) {
                posts.put(post.id(), withAuthor(post, null));
                changed++;
            }
        }
        return changed;
    }

    @Override
    public List<ExportedPost> authoredBy(UUID userId) {
        return posts.values().stream()
                .filter(p -> userId.equals(p.authorId()))
                .sorted(Comparator.comparing(Post::createdAt))
                .map(p -> new ExportedPost(
                        p.id(),
                        p.slug(),
                        p.content().title(),
                        p.content().excerpt(),
                        p.content().kind().value(),
                        p.body().html(),
                        p.status(),
                        p.createdAt(),
                        p.updatedAt(),
                        p.publishedAt(),
                        p.firstPublishedAt(),
                        List.of()))
                .toList();
    }

    private java.util.stream.Stream<Post> matching(Filter filter) {
        return posts.values().stream()
                .filter(p -> filter.authorId() == null || filter.authorId().equals(p.authorId()))
                .filter(p -> filter.status() == null || filter.status() == p.status())
                .filter(p -> filter.titleContains() == null
                        || p.content()
                                .title()
                                .toLowerCase(Locale.ROOT)
                                .contains(filter.titleContains().toLowerCase(Locale.ROOT)))
                .sorted(Comparator.comparing(Post::updatedAt)
                        .reversed()
                        .thenComparing(Post::id, Comparator.reverseOrder()))
                .map(p -> new Post(
                        p.id(),
                        p.slug(),
                        p.content(),
                        new PostBody("", ""),
                        p.status(),
                        p.authorId(),
                        p.publishedAt(),
                        p.scheduledAt(),
                        p.firstPublishedAt(),
                        p.slugFrozen(),
                        p.updatedContentAt(),
                        p.createdAt(),
                        p.updatedAt(),
                        p.version()));
    }

    // CMS-05: the Topic page and the Gotchas list. A test links Posts to Topics here (the JDBC adapter reads
    // content.post_topics).
    public final Map<UUID, Set<UUID>> topicLinks = new ConcurrentHashMap<>();

    @Override
    public List<Post> publishedInTopic(UUID topicId, int page, int size) {
        publishedCalls++;
        return page(inTopic(topicId), page, size);
    }

    @Override
    public long countPublishedInTopic(UUID topicId) {
        publishedCalls++;
        return inTopic(topicId).size();
    }

    @Override
    public List<Post> publishedGotchas(int page, int size) {
        publishedCalls++;
        return page(gotchas(), page, size);
    }

    @Override
    public long countPublishedGotchas() {
        publishedCalls++;
        return gotchas().size();
    }

    private List<Post> inTopic(UUID topicId) {
        return posts.values().stream()
                .filter(p -> p.status() == PostStatus.PUBLISHED)
                .filter(p -> topicLinks.getOrDefault(p.id(), Set.of()).contains(topicId))
                .toList();
    }

    private List<Post> gotchas() {
        return posts.values().stream()
                .filter(p -> p.status() == PostStatus.PUBLISHED
                        && p.content().kind().value().equals("gotcha"))
                .toList();
    }

    private static List<Post> page(List<Post> found, int page, int size) {
        return found.stream()
                .sorted(Comparator.comparing(Post::publishedAt)
                        .thenComparing(Post::id)
                        .reversed())
                .skip((long) page * size)
                .limit(size)
                .map(FakePostStore::copy)
                .toList();
    }

    private void checkSlug(Post post) {
        if (post.slug().equals(raceSlug) || slugTaken(post.slug(), post.id())) {
            throw new SlugTakenException(null);
        }
    }

    private static Post copy(Post p) {
        return p == null ? null : withAuthor(p, p.authorId());
    }

    private static Post withAuthor(Post p, UUID authorId) {
        return new Post(
                p.id(),
                p.slug(),
                p.content(),
                p.body(),
                p.status(),
                authorId,
                p.publishedAt(),
                p.scheduledAt(),
                p.firstPublishedAt(),
                p.slugFrozen(),
                p.updatedContentAt(),
                p.createdAt(),
                p.updatedAt(),
                p.version());
    }
}
