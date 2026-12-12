package com.edgefromzero.content.sitepage.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Administrator saving a Site page, and the request's address for the audit entry (null when there is none). */
public record PageEditor(UUID id, @Nullable String ip) {}
