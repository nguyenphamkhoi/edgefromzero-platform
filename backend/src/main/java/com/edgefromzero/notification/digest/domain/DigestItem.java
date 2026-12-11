package com.edgefromzero.notification.digest.domain;

/** One line of a digest: plain-text {@code title} and a {@code link} (site-relative before {@link DigestItems}). */
public record DigestItem(String title, String link) {}
