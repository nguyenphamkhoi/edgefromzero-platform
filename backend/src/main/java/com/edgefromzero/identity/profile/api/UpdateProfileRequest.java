package com.edgefromzero.identity.profile.api;

import jakarta.validation.constraints.Size;

/**
 * Any of the editable fields; an absent field is left as it is. The sizes here only bound the input: the exact rules
 * (trimming, control characters, URL shape, time zone) are the domain's.
 */
public record UpdateProfileRequest(
        @Size(max = 200) String displayName,
        @Size(max = 40) String handle,
        @Size(max = 2000) String bio,
        @Size(max = 500) String websiteUrl,
        @Size(max = 64) String timeZone) {}
