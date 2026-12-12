package com.edgefromzero.forum.activity.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.activity.domain.ActivityList;
import com.edgefromzero.forum.reaction.application.ReactionCounts;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-13: the public Forum activity of a Member's profile, by Handle. The Handle is resolved by
 * {@code MemberDirectory.findByHandles} (Phase 2 decision 54): an unknown Handle or a deleted account is
 * {@code 404 NOT_FOUND}, a banned or muted Member's activity stays visible. Hidden, pending and deleted posts are left out by
 * the queries. A summary costs one directory call and four counts; a list page one directory call, one page query and one
 * count. Visit data and Reports never reach these reads.
 */
@Service
public class ReadMemberActivity {

    static final int MAX_SIZE = 50;

    private static final Pattern HANDLE = Pattern.compile("[a-z0-9_]{3,20}");

    private final MemberDirectory members;
    private final ActivityStore store;

    public ReadMemberActivity(MemberDirectory members, ActivityStore store) {
        this.members = members;
        this.store = store;
    }

    @Transactional(readOnly = true)
    public MemberForumSummary getMemberForumSummary(String handle) {
        var memberId = resolve(handle);
        var counts = store.countsOf(Set.of(memberId)).getOrDefault(memberId, ActivityStore.PostCounts.NONE);
        var byKind = new ReactionCounts(
                count(counts, ReactionKind.THUMBS_UP),
                count(counts, ReactionKind.HEART),
                count(counts, ReactionKind.TARGET),
                count(counts, ReactionKind.BULB),
                count(counts, ReactionKind.LAUGH));
        return new MemberForumSummary(
                counts.threads(),
                counts.replies(),
                new MemberForumSummary.ReactionsReceived(counts.reactionsReceived(), byKind),
                counts.acceptedAnswers());
    }

    /**
     * One page of a list, newest first ({@code REACTED}: most Reactions first). {@code kind} names the list
     * ({@code THREADS}, {@code REPLIES}, {@code ACCEPTED}, {@code REACTED}); an unknown one, {@code page} below 0 or
     * {@code size} outside 1–50 is {@code 400 VALIDATION_FAILED}.
     */
    @Transactional(readOnly = true)
    public ActivityPage listMemberForumActivity(String handle, String kind, int page, int size) {
        var list = ActivityList.fromParam(kind)
                .orElseThrow(() -> invalid("kind must be THREADS, REPLIES, ACCEPTED or REACTED."));
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 50.");
        }
        var memberId = resolve(handle);
        var items = store.list(memberId, list, Math.multiplyExact(page, size), size);
        return new ActivityPage(items, page, size, store.count(memberId, list));
    }

    private UUID resolve(String handle) {
        var key = handle.toLowerCase(Locale.ROOT);
        if (!HANDLE.matcher(key).matches()) {
            throw notFound();
        }
        var member = members.findByHandles(Set.of(key)).get(key);
        if (member == null) {
            throw notFound();
        }
        return member.id();
    }

    private static int count(ActivityStore.PostCounts counts, ReactionKind kind) {
        return Math.toIntExact(counts.reactions(kind));
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Member not found.");
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
