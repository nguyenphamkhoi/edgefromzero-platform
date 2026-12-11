package com.edgefromzero.identity.deletion.api;

import java.time.Instant;

/** The answer of the deletion request: when the account will be deleted unless the member logs in before. */
public record DeletionScheduledResponse(Instant deletionDueAt) {}
