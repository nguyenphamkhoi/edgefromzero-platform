package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The check every forum write makes after {@code FORUM_PARTICIPATE} (Phase 2 decisions 11, 12): the Member is read
 * through {@code MemberDirectory} in the caller's transaction, and an active Mute answers {@code 403 MEMBER_MUTED}. No
 * local copy of the Mute and no subscriber to {@code identity.user.changed}. FRM-04 and later writes reuse it.
 */
@Component
public class ForumWriters {

    private final MemberDirectory members;

    public ForumWriters(MemberDirectory members) {
        this.members = members;
    }

    /** The writing Member; a muted one is refused, a deleted account is {@code 403 FORBIDDEN}. */
    public MemberDirectory.Member checkMayWrite(UUID memberId) {
        var member = members.find(Set.of(memberId)).get(memberId);
        if (member == null) {
            throw new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this.");
        }
        if (member.muted()) {
            throw new BusinessException(
                    ThreadErrorCode.MEMBER_MUTED, "You are muted and cannot write in the forum for now.");
        }
        return member;
    }
}
