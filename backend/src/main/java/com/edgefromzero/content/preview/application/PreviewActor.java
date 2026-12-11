package com.edgefromzero.content.preview.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Who shares a Preview link: the account id of the token, whether it holds {@code POST_PUBLISH} (which reaches every
 * Post), and the request's address for the audit entry (null when none).
 */
public record PreviewActor(
        UUID id, boolean seesAll, @Nullable String ip) {}
