package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;

/** A linked sign-in provider (IDN-08). */
public record OauthLinkInfo(String provider, Instant linkedAt) {}
