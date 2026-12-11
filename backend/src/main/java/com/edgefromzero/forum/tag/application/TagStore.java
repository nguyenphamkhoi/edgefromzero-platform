package com.edgefromzero.forum.tag.application;

import com.edgefromzero.forum.tag.domain.Tag;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code forum.tags} and {@code forum.thread_tags}. */
public interface TagStore {

    /** Every Tag by name, each with the count of its visible Threads, in one query. */
    List<TagView> listWithThreadCounts();

    /** The count of the visible Threads that carry the Tag. */
    long threadCount(UUID tagId);

    Optional<Tag> findById(UUID id);

    Optional<Tag> findBySlug(String slug);

    /** True when a Tag other than {@code except} (null for none) holds {@code slug}. */
    boolean slugTaken(String slug, @Nullable UUID except);

    /** Throws {@link TagSlugTakenException} when {@code tags_slug_uq} refuses the Slug. */
    void insert(Tag tag, String actor);

    /** Writes the name; false when the Tag is gone. */
    boolean rename(Tag tag, String actor);

    /** Deletes a Tag and, through the foreign key's cascade, its {@code thread_tags} rows; false when it was gone. */
    boolean delete(UUID id);

    /**
     * The ids of {@code ids} that name a Tag, each row locked ({@code FOR KEY SHARE}) to the end of the transaction, so a
     * Tag deleted meanwhile waits and then removes the rows this transaction adds.
     */
    Set<UUID> lockExisting(Set<UUID> ids);

    /** Makes {@code tagIds} the Thread's Tags: the others are deleted, the missing ones added. */
    void replaceThreadTags(UUID threadId, Set<UUID> tagIds, Instant now);

    /** The Tags of each Thread by name, in one query; a Thread without a Tag is absent. */
    Map<UUID, List<ThreadTag>> tagsOf(Collection<UUID> threadIds);
}
