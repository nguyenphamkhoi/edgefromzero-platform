package com.edgefromzero.content.post.domain;

/**
 * Why a Revision was written (CMS-03, Phase 2 decision 45). {@code PREVIEW} pins an unsubmitted Draft for a Preview link
 * (CMS-15) and is never a "last published" Revision; {@code IMPORT} is written by the Phase 4 import.
 */
public enum RevisionReason {
    SUBMIT,
    EDIT_PUBLISHED,
    RESTORE,
    PREVIEW,
    IMPORT
}
