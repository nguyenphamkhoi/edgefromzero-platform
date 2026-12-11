package com.edgefromzero.forum.tag.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.tag.domain.TagRejectedException;
import com.edgefromzero.forum.tag.domain.TagSelection;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The Tags of Threads (FRM-02), for the Thread application methods: the check of a selection (at most 3 known ids, none
 * repeated, else {@code 400 VALIDATION_FAILED}), the write of a Thread's set, the Tags of a page in one query, and the
 * Tag of the list filter. Runs inside the caller's transaction.
 */
@Component
public class ThreadTags {

    private final TagStore tags;

    public ThreadTags(TagStore tags) {
        this.tags = tags;
    }

    /** The checked shape of {@code tagIds}: at most 3, none repeated or empty. Whether they exist is checked on write. */
    public Set<UUID> select(List<UUID> tagIds) {
        try {
            return TagSelection.of(tagIds);
        } catch (TagRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    /**
     * Checks that every id of {@code selection} names a Tag ({@code 400 VALIDATION_FAILED} otherwise) and locks those
     * Tags to the end of the transaction, so a Tag deleted meanwhile waits for the write.
     */
    public void requireKnown(Set<UUID> selection) {
        if (!selection.isEmpty() && tags.lockExisting(selection).size() != selection.size()) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "tagIds holds an unknown tag.");
        }
    }

    /** Makes {@code selection} (checked by {@link #requireKnown}) the Thread's Tags. */
    public void attach(UUID threadId, Set<UUID> selection, Instant now) {
        tags.replaceThreadTags(threadId, selection, now);
    }

    /** The Tags of every Thread of a page, by name; one query, none when the page is empty. */
    public Map<UUID, List<ThreadTag>> of(Collection<UUID> threadIds) {
        return threadIds.isEmpty() ? Map.of() : tags.tagsOf(threadIds);
    }

    /** The Tags of one Thread, by name. */
    public List<ThreadTag> of(UUID threadId) {
        return tags.tagsOf(List.of(threadId)).getOrDefault(threadId, List.of());
    }

    /** The id of the Tag of a filter Slug; an unknown Slug is {@code 404 TAG_NOT_FOUND}. */
    public UUID idOfSlug(String slug) {
        return tags.findBySlug(slug)
                .orElseThrow(() -> new BusinessException(TagErrorCode.TAG_NOT_FOUND, "Tag not found."))
                .id();
    }
}
