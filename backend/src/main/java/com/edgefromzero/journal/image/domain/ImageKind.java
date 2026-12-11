package com.edgefromzero.journal.image.domain;

/** An uploaded file (stored, served privately) or a TradingView snapshot link (stored as a link, never fetched). */
public enum ImageKind {
    FILE,
    LINK
}
