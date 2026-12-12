package com.edgefromzero.journal.mistake.application;

/** The answer of a merge: how many Trades had the source and now have the target. */
public record MergeResult(int movedTrades) {}
