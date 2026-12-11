package com.edgefromzero.forum.subscription.api;

import jakarta.validation.constraints.NotNull;

/** The account's forum settings. */
public record SetForumSettingsRequest(@NotNull Boolean autoWatch) {}
