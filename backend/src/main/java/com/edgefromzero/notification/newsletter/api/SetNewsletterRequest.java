package com.edgefromzero.notification.newsletter.api;

import jakarta.validation.constraints.NotNull;

/** Body of {@code PUT /api/v1/me/newsletter}. */
public record SetNewsletterRequest(@NotNull Boolean subscribed) {}
