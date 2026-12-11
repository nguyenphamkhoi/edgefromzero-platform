package com.edgefromzero.journal.importing.domain;

/** The kind of file an Import read, told from its content (JRN-03 §3): an MT5 history report (HTML) or a CSV. */
public enum ImportFormat {
    MT5_HTML,
    CSV
}
