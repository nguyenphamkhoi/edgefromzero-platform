package com.edgefromzero.forum.moderation.api;

import jakarta.validation.constraints.NotNull;

/** True locks the Thread, false unlocks it. */
record LockThreadRequest(@NotNull Boolean locked) {}
