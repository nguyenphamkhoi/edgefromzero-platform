package com.edgefromzero.journal.mistake.domain;

/**
 * A merge whose source and target are the same Mistake, or one of them is retired; answered as
 * {@code 409 MISTAKE_MERGE_INVALID} (decision 21).
 */
public class MistakeMergeInvalidException extends RuntimeException {

    public MistakeMergeInvalidException() {
        super("The merge needs two different, active mistakes");
    }
}
