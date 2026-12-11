package com.edgefromzero.forum.thread.domain;

/** Who sees a Thread: everyone ({@code VISIBLE}), staff only after a hide (FRM-08), or a post awaiting approval (FRM-14). */
public enum ThreadStatus {
    VISIBLE,
    HIDDEN,
    PENDING_APPROVAL
}
