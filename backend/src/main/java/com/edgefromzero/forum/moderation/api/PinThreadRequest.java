package com.edgefromzero.forum.moderation.api;

import com.edgefromzero.forum.thread.domain.Pinned;
import jakarta.validation.constraints.NotNull;

/** Where to pin the Thread: {@code NONE} unpins it. */
record PinThreadRequest(@NotNull Pinned scope) {}
