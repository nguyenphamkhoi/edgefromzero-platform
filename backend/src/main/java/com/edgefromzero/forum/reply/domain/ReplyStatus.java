package com.edgefromzero.forum.reply.domain;

/** Who sees a Reply: everyone ({@code VISIBLE}), staff only after a hide (FRM-08), or a post awaiting approval (FRM-14). */
public enum ReplyStatus {
    VISIBLE,
    HIDDEN,
    PENDING_APPROVAL
}
