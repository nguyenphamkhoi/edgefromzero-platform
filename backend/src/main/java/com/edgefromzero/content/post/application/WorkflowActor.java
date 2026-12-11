package com.edgefromzero.content.post.application;

import java.util.UUID;

/**
 * Who moves a Post through the Publishing workflow: the account id of the token, whether it holds
 * {@code POST_PUBLISH} (which reaches every Post), and the request's address for the audit entry (null when none).
 */
public record WorkflowActor(UUID id, boolean seesAll, String ip) {}
