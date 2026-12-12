package com.edgefromzero.notification.digest.api;

import com.edgefromzero.notification.digest.domain.DigestFrequency;
import jakarta.validation.constraints.NotNull;

/** How often the Member wants the digest. */
public record SetDigestFrequencyRequest(@NotNull DigestFrequency frequency) {}
