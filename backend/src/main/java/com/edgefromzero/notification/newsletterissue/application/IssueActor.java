package com.edgefromzero.notification.newsletterissue.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Administrator acting on an issue, and the request's address for the audit entry (null when there is none). */
public record IssueActor(UUID id, @Nullable String ip) {}
