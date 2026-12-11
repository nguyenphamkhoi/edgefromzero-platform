package com.edgefromzero.forum.reply.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's Replies for their data export (IDN-12, decision 33): Thread number, Reply number, body text, creation. */
@Service
public class ReplyExport {

    private final ReplyStore replies;

    public ReplyExport(ReplyStore replies) {
        this.replies = replies;
    }

    @Transactional(readOnly = true)
    public List<ReplyStore.ExportedReply> repliesOf(UUID userId) {
        return replies.authoredBy(userId);
    }
}
