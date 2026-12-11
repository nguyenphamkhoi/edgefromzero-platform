package com.edgefromzero.forum.reply.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-04: every visitor reads a visible Thread's Replies by number, 20 to a page by default: hidden ones left out, deleted
 * ones as placeholders. A page costs one Thread read, one page query (the answered numbers joined in), one count and one
 * {@code MemberDirectory} call.
 */
@Service
public class ReadReplies {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private final ReplyStore replies;
    private final ThreadStore threads;
    private final MemberDirectory members;

    public ReadReplies(ReplyStore replies, ThreadStore threads, MemberDirectory members) {
        this.replies = replies;
        this.threads = threads;
        this.members = members;
    }

    /** {@code page} from 0, {@code size} 1–50; an unknown or hidden Thread is {@code 404 THREAD_NOT_FOUND}. */
    @Transactional(readOnly = true)
    public ReplyPage listReplies(long threadNumber, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 50.");
        }
        var thread = threads.findVisibleByNumber(threadNumber)
                .orElseThrow(() -> new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found."));
        var found = replies.listVisible(thread.id(), page, size);
        var authors = ReplyViews.authorsOf(members, found);
        var items = found.stream().map(reply -> ReplyViews.view(reply, authors)).toList();
        return new ReplyPage(items, page, size, replies.countVisible(thread.id()));
    }
}
