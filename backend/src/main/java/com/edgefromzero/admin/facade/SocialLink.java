package com.edgefromzero.admin.facade;

/** One entry of {@code site.socialLinks}: a label shown as plain text and an {@code https} address. */
public record SocialLink(String name, String url) {}
