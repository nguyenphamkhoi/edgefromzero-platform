package com.edgefromzero.identity.oauth.api;

import java.time.Instant;

/** One linked login of the signed-in member. */
record LinkedLoginResponse(String provider, Instant linkedAt) {}
