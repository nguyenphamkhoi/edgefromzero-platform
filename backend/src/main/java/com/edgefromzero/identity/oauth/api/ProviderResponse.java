package com.edgefromzero.identity.oauth.api;

/** A provider the visitor can sign in with: {@code id} is {@code google}, {@code github} or {@code fake}. */
record ProviderResponse(String id, String name) {}
