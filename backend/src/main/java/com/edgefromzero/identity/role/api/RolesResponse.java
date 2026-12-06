package com.edgefromzero.identity.role.api;

import java.util.List;
import java.util.UUID;

/** The account's roles after the change. */
record RolesResponse(UUID userId, List<String> roles) {}
