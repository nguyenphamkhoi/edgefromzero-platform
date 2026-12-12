package com.edgefromzero.journal.image.application;

import java.io.InputStream;

/** The bytes of an image file, opened after the owner check; the caller closes {@code content}. */
public record ImageContent(InputStream content, String contentType, long size) {}
