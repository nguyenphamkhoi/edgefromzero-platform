package com.edgefromzero.journal.mistake.domain;

/** A merged Mistake cannot be made active again; answered as {@code 409 MISTAKE_MERGED}. */
public class MistakeMergedException extends RuntimeException {

    public MistakeMergedException() {
        super("A merged mistake stays retired");
    }
}
