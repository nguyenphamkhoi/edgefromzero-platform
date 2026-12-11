package com.edgefromzero.content.discussion.application;

import org.springframework.lang.Nullable;

/**
 * The Discussion thread of a Published Post on its page (CMS-08): {@code thread} is null while the forum has not
 * created it yet, or while it is hidden.
 */
public record PostDiscussionView(@Nullable DiscussionThreadView thread) {}
