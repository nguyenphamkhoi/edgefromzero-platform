package com.edgefromzero.identity.signingkey.application;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Configuration of the signing keys: the folder of the PEM files, the active kid, whether a missing file may be generated
 * (local profile only) and the access-token lifetime that a rotated key stays accepted for.
 */
public record SigningKeySettings(Path dir, String activeKid, boolean generateMissing, Duration accessTokenTtl) {}
