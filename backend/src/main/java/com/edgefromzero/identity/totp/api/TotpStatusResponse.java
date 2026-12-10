package com.edgefromzero.identity.totp.api;

import java.time.Instant;

/** Whether two-factor authentication is on, since when, and how many recovery codes are unused. */
public record TotpStatusResponse(boolean enabled, Instant confirmedAt, int recoveryCodesLeft) {}
