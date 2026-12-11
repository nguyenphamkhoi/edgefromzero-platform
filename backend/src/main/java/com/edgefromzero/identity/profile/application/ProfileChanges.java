package com.edgefromzero.identity.profile.application;

/** The fields of a PATCH; a null field is left as it is, a blank bio or website clears it. */
public record ProfileChanges(String displayName, String handle, String bio, String websiteUrl, String timeZone) {}
