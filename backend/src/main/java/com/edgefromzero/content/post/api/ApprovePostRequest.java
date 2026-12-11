package com.edgefromzero.content.post.api;

import java.time.Instant;
import org.springframework.lang.Nullable;

/** Approve now ({@code publishAt} absent) or at a time in the future (UTC); the future check is the domain's. */
public record ApprovePostRequest(@Nullable Instant publishAt) {}
