package com.edgefromzero.forum.mention.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.MentionMarkup;
import com.edgefromzero.common.html.SanitizedHtml;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.mention.domain.MentionRules;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-05: the {@code @handle} Mentions of the forum's writes, in two steps the write calls in its own transaction.
 *
 * <ol>
 *   <li>{@link #link}: after sanitizing, the handles of the body's tokens are looked up through
 *       {@link MemberDirectory#findByHandles} and the first {@link MentionRules#MAX} known ones become profile links;
 *       links the client sent are unwrapped first, so only this lookup decides them.
 *   <li>{@link #record}: after the post is saved, its {@code forum.mentions} rows follow the links (the author never
 *       recorded) and {@code forum.member.mentioned} names the newly mentioned Members who have not set the Thread (or
 *       its Category) to Muted. A post waiting for approval can call this step once it is approved (Phase 2 decision
 *       53, FRM-14).
 * </ol>
 */
@Service
public class Mentions {

    /** How many handles one directory call asks for; a body naming more asks again until enough are found. */
    static final int LOOKUP_CHUNK = 50;

    private final MentionStore store;
    private final MemberDirectory members;
    private final RecipientPicker recipients;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public Mentions(
            MentionStore store,
            MemberDirectory members,
            RecipientPicker recipients,
            OutboxPublisher outbox,
            Clock clock) {
        this.store = store;
        this.members = members;
        this.recipients = recipients;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** The cleaned body with the Mention links of the first ten known handles; unknown handles stay text. */
    public LinkedBody link(SanitizedHtml clean) {
        var handles = MentionMarkup.handlesIn(clean.html());
        if (handles.isEmpty() && !clean.html().contains("data-mention")) {
            return new LinkedBody(clean.html(), clean.text(), List.of());
        }
        var known = new HashMap<String, UUID>();
        var linked = List.<String>of();
        for (var from = 0; from < handles.size() && linked.size() < MentionRules.MAX; from += LOOKUP_CHUNK) {
            var chunk = handles.subList(from, Math.min(from + LOOKUP_CHUNK, handles.size()));
            members.findByHandles(Set.copyOf(chunk)).forEach((handle, member) -> known.put(handle, member.id()));
            linked = MentionRules.firstKnown(handles.subList(0, from + chunk.size()), known, MentionRules.MAX);
        }
        var html = MentionMarkup.link(clean.html(), new LinkedHashSet<>(linked));
        return new LinkedBody(
                html.html(), html.text(), linked.stream().map(known::get).toList());
    }

    /**
     * Records the saved post's Mentions and publishes {@code forum.member.mentioned} for the newly mentioned Members, if
     * any is left once the author and those who muted the Thread are taken out.
     *
     * @param linkedIds the Members linked in the saved body ({@link LinkedBody#linkedIds()})
     * @return every Member the post now mentions (never the author), for the Reply's watcher list (decision 19)
     */
    @Transactional
    public Set<UUID> record(MentionedPost post, List<UUID> linkedIds) {
        var recorded = store.mentionedIn(post.target(), post.targetId());
        var change = MentionRules.Change.of(linkedIds, post.authorId(), recorded);
        if (!change.removed().isEmpty()) {
            store.delete(post.target(), post.targetId(), change.removed());
        }
        if (!change.added().isEmpty()) {
            store.insert(post.target(), post.targetId(), change.added(), clock.instant());
            var told = recipients.notMuted(post.threadId(), post.categoryId(), change.added());
            if (!told.isEmpty()) {
                outbox.publish(
                        ForumModuleConfig.SCHEMA,
                        MentionEvents.MENTIONED,
                        MentionEvents.VERSION,
                        new MentionEvents.MemberMentioned(
                                post.threadId(), post.replyId(), post.replyNumber(), post.authorId(), told));
            }
        }
        return Set.copyOf(change.mentioned());
    }
}
