package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-03: an Author lists and views the Revisions of their own Post ({@code POST_WRITE}); a holder of
 * {@code POST_PUBLISH} reaches every Post, another Author's Post answers {@code 404}. The restore is a Post edit
 * ({@link ManagePosts#restorePostRevision}). The content-internal reads {@link #lastPublished} (for ADM-07),
 * {@link #latestNumber} and {@link #find} (for CMS-15) check nothing: their callers' application methods do.
 */
@Service
public class PostRevisions {

    public static final int MAX_SIZE = 100;

    private final PostRevisionStore revisions;
    private final PostStore posts;
    private final MemberDirectory members;

    public PostRevisions(PostRevisionStore revisions, PostStore posts, MemberDirectory members) {
        this.revisions = revisions;
        this.posts = posts;
        this.members = members;
    }

    /** The Post's Revisions, newest first, with who made each one (one directory call per page). */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public RevisionPage listPostRevisions(Editor editor, UUID postId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        reachable(editor, postId);
        var rows = revisions.page(postId, page, size);
        var ids = new HashSet<UUID>();
        rows.forEach(row -> accountId(row.createdBy()).ifPresent(ids::add));
        var who = ids.isEmpty() ? Map.<UUID, MemberDirectory.Member>of() : members.find(ids);
        var items = rows.stream()
                .map(row -> new RevisionListItem(
                        row.number(),
                        row.reason(),
                        row.title(),
                        row.createdAt(),
                        author(row.createdBy(), who),
                        row.hasReviewComment()))
                .toList();
        return new RevisionPage(items, page, size, revisions.count(postId));
    }

    /** One Revision with its body and Review comment; an unknown number answers {@code 404}. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional(readOnly = true)
    public RevisionView viewPostRevision(Editor editor, UUID postId, int number) {
        reachable(editor, postId);
        var revision = revisions.find(postId, number).orElseThrow(PostRevisions::notFound);
        var who = accountId(revision.createdBy())
                .map(id -> members.find(Set.of(id)))
                .orElse(Map.of());
        return new RevisionView(
                revision.number(),
                revision.reason(),
                revision.title(),
                revision.excerpt(),
                revision.bodyHtml(),
                revision.reviewComment(),
                revision.createdAt(),
                author(revision.createdBy(), who));
    }

    /**
     * Content-internal (ADM-07): the Revision that was live last, never a {@code PREVIEW} one; empty for a Post that was
     * never published.
     */
    @Transactional(readOnly = true)
    public Optional<PostRevision> lastPublished(UUID postId) {
        return revisions.lastPublished(postId);
    }

    /** Content-internal (CMS-15): the Post's highest Revision number, 0 when it has none. */
    @Transactional(readOnly = true)
    public int latestNumber(UUID postId) {
        return revisions.latestNumber(postId);
    }

    /** Content-internal (CMS-15): one Revision of the Post by its number. */
    @Transactional(readOnly = true)
    public Optional<PostRevision> find(UUID postId, int number) {
        return revisions.find(postId, number);
    }

    private void reachable(Editor editor, UUID postId) {
        if (!posts.reachableBy(postId, editor.id(), editor.seesAll())) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found.");
        }
    }

    static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Revision not found.");
    }

    /** The account id in {@code created_by}; empty for {@code system} or anything that is no account id. */
    private static Optional<UUID> accountId(String createdBy) {
        try {
            return Optional.of(UUID.fromString(createdBy));
        } catch (IllegalArgumentException notAnAccount) {
            return Optional.empty();
        }
    }

    private static AuthorView author(String createdBy, Map<UUID, MemberDirectory.Member> who) {
        return accountId(createdBy)
                .map(who::get)
                .map(member -> new AuthorView(member.id(), member.handle(), member.displayName(), member.avatarUrl()))
                .orElse(null);
    }
}
