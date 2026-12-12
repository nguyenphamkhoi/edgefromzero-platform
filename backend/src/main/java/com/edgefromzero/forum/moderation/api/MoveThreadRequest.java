package com.edgefromzero.forum.moderation.api;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The Category to move the Thread to. */
record MoveThreadRequest(@NotNull UUID categoryId) {}
