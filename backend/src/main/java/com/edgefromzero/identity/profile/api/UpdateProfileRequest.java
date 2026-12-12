package com.edgefromzero.identity.profile.api;

import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/**
 * Any of the editable fields; an absent field is left as it is. The sizes here only bound the input: the exact rules
 * (trimming, control characters, URL shape, time zone) are the domain's.
 */
public record UpdateProfileRequest(
        @Size(max = 200) @Nullable String displayName,
        @Size(max = 40) @Nullable String handle,
        @Size(max = 2000) @Nullable String bio,
        @Size(max = 500) @Nullable String websiteUrl,
        @Size(max = 64) @Nullable String timeZone) {}
