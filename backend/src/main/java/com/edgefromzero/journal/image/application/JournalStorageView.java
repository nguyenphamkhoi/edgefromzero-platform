package com.edgefromzero.journal.image.application;

/** The member's journal image usage and quota ({@code quota.journalImageMb}), both in bytes. */
public record JournalStorageView(long usedBytes, long quotaBytes) {}
