package com.edgefromzero.forum.tag.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.category.application.StaffActor;
import com.edgefromzero.forum.tag.domain.Tag;
import com.edgefromzero.forum.tag.domain.TagName;
import com.edgefromzero.forum.tag.domain.TagRejectedException;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-02: every visitor lists the Tags; a Moderator ({@code FORUM_MODERATE}, which needs {@code mfa: true}) creates,
 * renames and deletes them. Each change writes its audit entry ({@code tag.created}, {@code tag.renamed},
 * {@code tag.deleted}) through the forum outbox in the same transaction. No event.
 */
@Service
public class ManageTags {

    static final String TARGET = "tag";
    static final String CREATED = "tag.created";
    static final String RENAMED = "tag.renamed";
    static final String DELETED = "tag.deleted";

    private final TagStore tags;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageTags(TagStore tags, MemberDirectory members, AuditRecorder audit, Clock clock) {
        this.tags = tags;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
    }

    /** Every Tag by name with the count of its visible Threads (hidden and pending ones are not counted). */
    @Transactional(readOnly = true)
    public List<TagView> listTags() {
        return tags.listWithThreadCounts();
    }

    /** A new Tag whose Slug is made from {@code name}; a Slug another Tag holds is {@code 409 TAG_SLUG_TAKEN}. */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public TagView createTag(StaffActor actor, String name) {
        var now = clock.instant();
        var tag = Tag.create(Ids.newId(), name(name), now);
        if (tags.slugTaken(tag.slug(), null)) {
            throw slugTaken();
        }
        try {
            tags.insert(tag, actor.id().toString());
        } catch (TagSlugTakenException taken) {
            throw slugTaken();
        }
        record(actor, CREATED, tag.id(), null, tag.auditFields(), now);
        return new TagView(tag.id(), tag.slug(), tag.name(), 0);
    }

    /**
     * Gives the Tag a new name and keeps its Slug. A name whose Slug another Tag holds is {@code 409 TAG_SLUG_TAKEN}, so
     * two Tags never read alike; the same name writes nothing and records no audit entry.
     */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public TagView renameTag(StaffActor actor, UUID id, String name) {
        var next = name(name);
        var tag = found(id);
        var before = tag.name();
        var now = clock.instant();
        if (tag.rename(next, now)) {
            if (tags.slugTaken(next.slug(), id)) {
                throw slugTaken();
            }
            if (!tags.rename(tag, actor.id().toString())) {
                throw notFound();
            }
            record(actor, RENAMED, id, Map.of("name", before), Map.of("name", tag.name()), now);
        }
        return new TagView(tag.id(), tag.slug(), tag.name(), tags.threadCount(id));
    }

    /** Deletes a Tag and takes it off every Thread; the Threads are otherwise unchanged. */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public void deleteTag(StaffActor actor, UUID id) {
        var tag = found(id);
        if (!tags.delete(id)) {
            throw notFound();
        }
        record(actor, DELETED, id, tag.auditFields(), null, clock.instant());
    }

    private Tag found(UUID id) {
        return tags.findById(id).orElseThrow(ManageTags::notFound);
    }

    private static TagName name(String raw) {
        try {
            return TagName.of(raw);
        } catch (TagRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private void record(
            StaffActor actor,
            String action,
            UUID id,
            Map<String, Object> before,
            Map<String, Object> after,
            Instant at) {
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(), label(actor.id()), action, TARGET, id.toString(), actor.ip(), before, after, at));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static BusinessException notFound() {
        return new BusinessException(TagErrorCode.TAG_NOT_FOUND, "Tag not found.");
    }

    private static BusinessException slugTaken() {
        return new BusinessException(TagErrorCode.TAG_SLUG_TAKEN, "Another tag already has this name.");
    }
}
