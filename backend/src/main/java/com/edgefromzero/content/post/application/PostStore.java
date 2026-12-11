package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.posts}. */
public interface PostStore {

    /** The staff list's filter: {@code authorId} null for every Author, the others null for no filter. */
    record Filter(UUID authorId, PostStatus status, String titleContains) {}

    /** A Post of the owner's data export (decision 33), with its Revisions oldest first (CMS-03). */
    record ExportedPost(
            UUID id,
            String slug,
            String title,
            String excerpt,
            String kind,
            String bodyHtml,
            PostStatus status,
            Instant createdAt,
            Instant updatedAt,
            Instant publishedAt,
            Instant firstPublishedAt,
            List<PostRevisionStore.ExportedRevision> revisions) {

        public ExportedPost withRevisions(List<PostRevisionStore.ExportedRevision> list) {
            return new ExportedPost(
                    id,
                    slug,
                    title,
                    excerpt,
                    kind,
                    bodyHtml,
                    status,
                    createdAt,
                    updatedAt,
                    publishedAt,
                    firstPublishedAt,
                    list);
        }
    }

    Optional<Post> findById(UUID id);

    /**
     * True when the Post exists and the editor reaches it (its Author, or {@code seesAll}); reads no body (CMS-03's
     * revision reads).
     */
    boolean reachableBy(UUID postId, UUID editorId, boolean seesAll);

    /** True when a Post other than {@code exceptPostId} (null for none) holds {@code slug}. */
    boolean slugTaken(String slug, UUID exceptPostId);

    /**
     * {@link #slugTaken}, or the Slug's path {@code /posts/<slug>/} is the source of a Redirect (CMS-06): a new Slug
     * never takes an old address that still redirects.
     */
    boolean slugUnavailable(String slug, UUID exceptPostId);

    /** Throws {@link SlugTakenException} when {@code posts_slug_uq} refuses the Slug. */
    void insert(Post post, String actor);

    /**
     * Writes the edit only when the stored version is {@code expectedVersion}, and raises the version by one; false when
     * it is not (another edit won). Throws {@link SlugTakenException} when {@code posts_slug_uq} refuses the Slug.
     */
    boolean update(Post post, long expectedVersion, String actor);

    /**
     * Writes a workflow transition (status, {@code published_at}, {@code scheduled_at}, {@code first_published_at},
     * {@code slug_frozen}) only when the stored version is {@code expectedVersion}, and raises the version by one; false
     * when it is not (a concurrent change won).
     */
    boolean updateStatus(Post post, long expectedVersion, String actor);

    /** The ids of Scheduled Posts whose time is at or before {@code now}, earliest first, at most {@code limit}. */
    List<UUID> dueScheduled(Instant now, int limit);

    /** One page, newest {@code updated_at} first; the body is not read, so each Post's body is empty. */
    List<Post> search(Filter filter, int page, int size);

    long count(Filter filter);

    /**
     * One page of Published Posts, newest {@code published_at} first (CMS-12); each Post's body holds its plain text only
     * (the HTML is empty), for the Reading time.
     */
    List<Post> published(int page, int size);

    long countPublished();

    /** The Post holding {@code slug} when it is Published, with its body; any other status is empty (CMS-12). */
    Optional<Post> findPublishedBySlug(String slug);

    /** Sets {@code author_id} to NULL on every Post of the account; the number of Posts changed. */
    int clearAuthor(UUID userId);

    /** The account's Posts, oldest first. */
    List<ExportedPost> authoredBy(UUID userId);

    /**
     * One page of the Published Posts of one Topic, newest {@code published_at} first (CMS-05); each body holds its plain
     * text only, as {@link #published} does.
     */
    List<Post> publishedInTopic(UUID topicId, int page, int size);

    long countPublishedInTopic(UUID topicId);

    /** One page of Published Gotchas, newest {@code published_at} first (CMS-05); each body is empty. */
    List<Post> publishedGotchas(int page, int size);

    long countPublishedGotchas();
}
