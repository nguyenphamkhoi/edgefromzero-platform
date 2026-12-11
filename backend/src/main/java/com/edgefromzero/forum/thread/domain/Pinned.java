package com.edgefromzero.forum.thread.domain;

/** Where a Thread is pinned (set by FRM-08): nowhere, at the top of its Category, or at the top of every list. */
public enum Pinned {
    NONE,
    CATEGORY,
    GLOBAL
}
