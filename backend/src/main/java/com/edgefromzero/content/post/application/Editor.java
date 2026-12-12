package com.edgefromzero.content.post.application;

import java.util.UUID;

/**
 * Who edits: the account id of the token and whether it holds {@code POST_PUBLISH}, which widens reads and edits to
 * every Post. The controller reads both from the token; {@code POST_WRITE} itself is checked on every method.
 */
public record Editor(UUID id, boolean seesAll) {}
