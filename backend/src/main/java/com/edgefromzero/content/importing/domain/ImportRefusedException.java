package com.edgefromzero.content.importing.domain;

/**
 * One piece of the Import bundle cannot be imported: the message is the reason the outcome lists, naming the field or
 * the image. The import answers it as a {@code REFUSED} outcome, never as an error, so the loop over the bundle goes on.
 */
public class ImportRefusedException extends RuntimeException {

    public ImportRefusedException(String message) {
        super(message);
    }
}
