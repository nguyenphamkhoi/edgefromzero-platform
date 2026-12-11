package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.identity.sanction.domain.SanctionKind;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A sanction as staff see it; {@code issuedBy} is the issuer's handle, {@code until} null means permanent. */
public record SanctionView(
        UUID id, SanctionKind kind, String reason, @Nullable Instant until, String issuedBy, Instant issuedAt) {}
