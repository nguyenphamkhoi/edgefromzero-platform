package com.edgefromzero.identity.totp.api;

import java.time.Instant;
import org.springframework.lang.Nullable;

/** Whether two-factor authentication is on, since when, and how many recovery codes are unused. */
public record TotpStatusResponse(boolean enabled, @Nullable Instant confirmedAt, int recoveryCodesLeft) {}
