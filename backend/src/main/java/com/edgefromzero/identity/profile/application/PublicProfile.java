package com.edgefromzero.identity.profile.application;

import com.edgefromzero.identity.sanction.application.SanctionView;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The public fields only: never the email, the status or sessions. {@code sanctions} (the active ones) is set only
 * for staff holding {@code SANCTION_VIEW} and is absent from every other answer.
 */
public record PublicProfile(
        String handle,
        String displayName,
        @Nullable String avatarUrl,
        @Nullable String bio,
        @Nullable String websiteUrl,
        Instant joinedAt,
        int trustLevel,
        List<String> roles,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<SanctionView> sanctions) {

    public PublicProfile withSanctions(List<SanctionView> active) {
        return new PublicProfile(
                handle, displayName, avatarUrl, bio, websiteUrl, joinedAt, trustLevel, roles, List.copyOf(active));
    }
}
