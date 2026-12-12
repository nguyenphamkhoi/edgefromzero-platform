package com.edgefromzero.identity.trustlevel.api;

/** The account's trust level and lock after the call. */
record TrustLevelResponse(int trustLevel, boolean trustLevelLocked) {}
