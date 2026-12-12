package com.edgefromzero.identity.trustlevel.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The trust level to store and whether the nightly job leaves it alone; level 3 is always locked. */
record TrustLevelRequest(
        @NotNull @Min(0) @Max(3) Integer level, @NotNull Boolean locked) {}
