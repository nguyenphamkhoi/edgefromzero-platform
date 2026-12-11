package com.edgefromzero.content.redirect.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Administrator changing a Slug or a Redirect, and the request's address for the audit entry (null when none). */
public record RedirectActor(UUID id, @Nullable String ip) {}
