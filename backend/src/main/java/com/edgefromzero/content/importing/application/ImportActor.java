package com.edgefromzero.content.importing.application;

import java.util.UUID;

/** The Administrator who runs the import (the author of every created Post) and the request's address for the audit. */
public record ImportActor(UUID id, String ip) {}
