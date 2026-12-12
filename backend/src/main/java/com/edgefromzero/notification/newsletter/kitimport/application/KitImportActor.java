package com.edgefromzero.notification.newsletter.kitimport.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Administrator running a Kit import, and the request's address for the audit entry (null when there is none). */
public record KitImportActor(UUID id, @Nullable String ip) {}
