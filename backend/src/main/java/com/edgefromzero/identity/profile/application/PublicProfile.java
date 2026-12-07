package com.edgefromzero.identity.profile.application;

import java.time.Instant;
import java.util.List;

/** The public fields only: never the email, the status, sessions or sanctions. */
public record PublicProfile(
        String handle,
        String displayName,
        String avatarUrl,
        String bio,
        String websiteUrl,
        Instant joinedAt,
        int trustLevel,
        List<String> roles) {}
