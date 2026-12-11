package com.edgefromzero.content.preview.application;

import java.time.Instant;

/**
 * A new Preview link, shown once to its issuer: {@code url} is {@code APP_PUBLIC_URL/preview#token=<raw>} (the token in
 * the fragment, ADR 0026), {@code revisionNumber} the Revision it shows, {@code expiresAt} when it stops working. The
 * URL holds the raw token, so {@code toString} hides it.
 */
public record PreviewLink(String url, int revisionNumber, Instant expiresAt) {

    @Override
    public String toString() {
        return "PreviewLink[url=***, revisionNumber=" + revisionNumber + ", expiresAt=" + expiresAt + "]";
    }
}
