package com.edgefromzero.forum.moderation.api;

import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** Why the Thread or Reply is hidden: plain text, 3–300 characters, shown to staff only (the audit entry). */
record HideRequest(@Nullable @Size(min = 3, max = 300) String reason) {}
