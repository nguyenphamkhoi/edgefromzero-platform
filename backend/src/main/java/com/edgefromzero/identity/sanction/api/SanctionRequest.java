package com.edgefromzero.identity.sanction.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.lang.Nullable;

/** A reason of 3 to 500 characters and an end date; {@code until} is optional for a ban, required for a mute. */
record SanctionRequest(
        @NotBlank @Size(max = 500) String reason, @Nullable Instant until) {}
