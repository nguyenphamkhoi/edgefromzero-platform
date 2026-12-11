package com.edgefromzero.content.post;

import com.edgefromzero.content.post.application.PostRevisionStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link PostRevisionStore} with the numbering of the JDBC adapter; reads Posts from a fake store. */
public class FakePostRevisionStore implements PostRevisionStore {

    private final List<PostRevision> rows = new ArrayList<>();
    private final FakePostStore posts;

    public FakePostRevisionStore(FakePostStore posts) {
        this.posts = posts;
    }

    public List<PostRevision> all() {
        return List.copyOf(rows);
    }

    /** Adds a Revision as stored, for reads that need one without a change. */
    public void add(PostRevision revision) {
        rows.add(revision);
    }

    @Override
    public synchronized int append(Post post, RevisionReason reason, String actor, Instant at) {
        var number = latestNumber(post.id()) + 1;
        rows.add(new PostRevision(
                post.id(),
                number,
                reason,
                post.content().title(),
                post.content().excerpt(),
                post.body().html(),
                null,
                at,
                actor));
        return number;
    }

    @Override
    public synchronized boolean commentNewestSubmit(UUID postId, String comment, String actor, Instant at) {
        var newest = newestSubmit(postId);
        if (newest.isEmpty()) {
            return false;
        }
        var old = newest.get();
        rows.set(
                rows.indexOf(old),
                new PostRevision(
                        old.postId(),
                        old.number(),
                        old.reason(),
                        old.title(),
                        old.excerpt(),
                        old.bodyHtml(),
                        comment,
                        old.createdAt(),
                        old.createdBy()));
        return true;
    }

    @Override
    public Optional<String> newestSubmitComment(UUID postId) {
        return newestSubmit(postId).map(PostRevision::reviewComment);
    }

    @Override
    public List<Summary> page(UUID postId, int page, int size) {
        return of(postId).stream()
                .sorted(Comparator.comparingInt(PostRevision::number).reversed())
                .skip((long) page * size)
                .limit(size)
                .map(r -> new Summary(
                        r.number(), r.reason(), r.title(), r.createdAt(), r.createdBy(), r.reviewComment() != null))
                .toList();
    }

    @Override
    public long count(UUID postId) {
        return of(postId).size();
    }

    @Override
    public Optional<PostRevision> find(UUID postId, int number) {
        return of(postId).stream().filter(r -> r.number() == number).findFirst();
    }

    @Override
    public int latestNumber(UUID postId) {
        return of(postId).stream().mapToInt(PostRevision::number).max().orElse(0);
    }

    @Override
    public Optional<PostRevision> lastPublished(UUID postId) {
        var post = posts.get(postId);
        if (post == null || post.firstPublishedAt() == null) {
            return Optional.empty();
        }
        var live = post.updatedContentAt() == null || post.publishedAt().isAfter(post.updatedContentAt())
                ? post.publishedAt()
                : post.updatedContentAt();
        return of(postId).stream()
                .filter(r ->
                        r.reason() != RevisionReason.PREVIEW && !r.createdAt().isAfter(live))
                .max(Comparator.comparingInt(PostRevision::number));
    }

    @Override
    public Map<UUID, List<ExportedRevision>> ofAuthor(UUID userId) {
        var byPost = new LinkedHashMap<UUID, List<ExportedRevision>>();
        rows.stream()
                .filter(r -> {
                    var post = posts.get(r.postId());
                    return post != null && userId.equals(post.authorId());
                })
                .sorted(Comparator.comparingInt(PostRevision::number))
                .forEach(r -> byPost.computeIfAbsent(r.postId(), id -> new ArrayList<>())
                        .add(new ExportedRevision(
                                r.number(),
                                r.reason(),
                                r.title(),
                                r.excerpt(),
                                r.bodyHtml(),
                                r.reviewComment(),
                                r.createdAt())));
        return byPost;
    }

    private List<PostRevision> of(UUID postId) {
        return rows.stream().filter(r -> r.postId().equals(postId)).toList();
    }

    private Optional<PostRevision> newestSubmit(UUID postId) {
        return of(postId).stream()
                .filter(r -> r.reason() == RevisionReason.SUBMIT)
                .max(Comparator.comparingInt(PostRevision::number));
    }
}
